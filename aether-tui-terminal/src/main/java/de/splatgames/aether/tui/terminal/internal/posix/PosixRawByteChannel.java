package de.splatgames.aether.tui.terminal.internal.posix;

import de.splatgames.aether.tui.terminal.RawByteChannel;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NonBlocking;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.VisibleForTesting;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.channels.ClosedChannelException;
import java.time.Duration;
import java.util.Objects;

import static java.lang.foreign.ValueLayout.JAVA_BYTE;

/**
 * The byte channel of a POSIX terminal, reading from one file descriptor and writing to another.
 *
 * <p>Every read first waits in {@code poll} and calls {@code read} only once the descriptor
 * reports input, hang-up or an error. A plain {@code read} would block indefinitely in the
 * terminal's line mode while a partial line is pending, and could never observe that the channel
 * was closed; with {@code poll} first, every call ends after at most its timeout. Terminal
 * {@code VMIN}/{@code VTIME} timeouts are not used because they change the terminal's settings and
 * do not apply in line mode.</p>
 *
 * <p>Native memory is allocated in a confined arena per call rather than kept per channel, so a
 * reader thread and a writer thread never share a segment and nothing needs to be freed when the
 * terminal closes.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>The only mutable state is {@code closed}, a volatile flag set once by
 * {@link #markClosed()} from any thread and read by the I/O threads. One thread may read and one
 * thread may write at a time.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (PosixTerminalProvider terminal =
 *              PosixTerminalProvider.open(LinuxTermios.INSTANCE, 0, 1, System.getenv());
 *      RawModeHandle raw = terminal.enterRawMode()) {
 *     RawByteChannel channel = terminal.channel();
 *     byte[] prompt = "> ".getBytes(StandardCharsets.UTF_8);
 *     channel.write(prompt, 0, prompt.length);
 *     byte[] buffer = new byte[64];
 *     int n = channel.read(buffer, 0, buffer.length, Duration.ofMillis(100));
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see PosixTerminalProvider#channel()
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class PosixRawByteChannel implements RawByteChannel {

    /**
     * The most bytes a single read stores, bounding the native buffer a call allocates.
     */
    static final int MAX_READ = 1 << 16;

    /** The bindings for {@code poll}, {@code read} and {@code write}. */
    @NotNull
    private final LibC libc;

    /** The platform facts: the {@code struct pollfd} layout, event bits and error numbers. */
    @NotNull
    private final PosixAbi abi;

    /** The descriptor read from; never closed by this channel. */
    private final int inputFd;

    /** The descriptor written to; never closed by this channel. */
    private final int outputFd;

    /**
     * Whether the channel is closed; volatile because {@link #markClosed()} and the I/O calls run
     * on different threads and no lock is held.
     */
    private volatile boolean closed;

    /**
     * Creates a channel over two open file descriptors, which it never closes.
     *
     * <p>The descriptors are not checked here; the terminal that creates the channel has already
     * verified that both are terminals.</p>
     *
     * @param libc     the bindings; must not be {@code null}
     * @param abi      the platform facts; must not be {@code null}
     * @param inputFd  the descriptor to read from
     * @param outputFd the descriptor to write to
     * @throws NullPointerException if {@code libc} or {@code abi} is {@code null}
     */
    PosixRawByteChannel(@NotNull final LibC libc, @NotNull final PosixAbi abi, final int inputFd, final int outputFd) {
        this.libc = Objects.requireNonNull(libc, "libc");
        this.abi = Objects.requireNonNull(abi, "abi");
        this.inputFd = inputFd;
        this.outputFd = outputFd;
    }

    /**
     * Marks the channel closed: later reads return {@code -1} and later writes throw
     * {@link ClosedChannelException}. Idempotent.
     *
     * <p>A read already waiting in {@code poll} is not woken; it observes the flag when its wait
     * ends.</p>
     */
    @NonBlocking
    void markClosed() {
        this.closed = true;
    }

    /**
     * Converts a read timeout to the millisecond argument of {@code poll}.
     *
     * <p>Rounds up, so that a positive timeout below one millisecond waits instead of spinning, and
     * clamps to {@link Integer#MAX_VALUE} before converting, because
     * {@link Duration#toMillis()} overflows for very large durations.</p>
     *
     * @param timeout a non-negative duration; must not be {@code null}
     * @return the timeout in whole milliseconds, rounded up, at most {@link Integer#MAX_VALUE}
     * @throws NullPointerException if {@code timeout} is {@code null}
     */
    @VisibleForTesting
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    static int toPollTimeout(@NotNull final Duration timeout) {
        if (timeout.compareTo(Duration.ofMillis(Integer.MAX_VALUE)) >= 0) {
            return Integer.MAX_VALUE;
        }
        final long millis = timeout.toMillis();
        final boolean hasRemainder = timeout.minusMillis(millis).isPositive();
        return (int) (hasRemainder ? millis + 1 : millis);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Waits in {@code poll} for {@code POLLIN} with the timeout rounded up to whole
     * milliseconds, then reads at most {@code min(length, 65536)} bytes into a native buffer and
     * copies them into {@code buffer}. The closed flag is checked before the wait, after a wait
     * that timed out, and again after {@code poll} reported readiness, so bytes that arrive after
     * {@link #markClosed()} stay unread. {@code EINTR} from either call and {@code EAGAIN} from
     * {@code read} return {@code 0}; a readiness report without input, hang-up or error returns
     * {@code 0} as well.</p>
     *
     * @param buffer  the array that receives the bytes; must not be {@code null}
     * @param offset  the index in {@code buffer} at which the first byte is stored
     * @param length  the maximum number of bytes to store
     * @param timeout the longest time to wait for the first byte; must not be {@code null} or
     *                negative
     * @return the number of bytes stored (at least 1), {@code 0} if nothing was read, or
     *         {@code -1} at end of input or when the channel is closed
     * @throws NullPointerException      if {@code buffer} or {@code timeout} is {@code null}
     * @throws IndexOutOfBoundsException if {@code offset} or {@code length} is negative or
     *                                   {@code offset + length > buffer.length}
     * @throws IllegalArgumentException  if {@code timeout} is negative
     * @throws IOException               if {@code poll} reports {@code POLLNVAL}, or if
     *                                   {@code poll} or {@code read} fails with an error not listed
     *                                   above; a failed call's message names the call, the
     *                                   descriptor and the error number
     */
    @Override
    @Blocking
    @Range(from = -1, to = MAX_READ)
    public int read(@NotNull final byte[] buffer,
                    @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
                    @Range(from = 0, to = Integer.MAX_VALUE) final int length,
                    @NotNull final Duration timeout)
            throws IOException {
        Objects.requireNonNull(buffer, "buffer");
        Objects.requireNonNull(timeout, "timeout");
        Objects.checkFromIndexSize(offset, length, buffer.length);
        if (timeout.isNegative()) {
            throw new IllegalArgumentException("timeout must not be negative: " + timeout);
        }
        if (this.closed) {
            return -1;
        }
        if (length == 0) {
            return 0;
        }

        final int count = Math.min(length, MAX_READ);
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = this.libc.allocateCallState(arena);
            final MemorySegment pollfd = arena.allocate(this.abi.pollfdLayout());
            this.abi.setPollFd(pollfd, this.inputFd, this.abi.pollIn());
            final int ready = this.libc.poll(state, pollfd, 1, toPollTimeout(timeout));
            if (ready == -1) {
                final int errno = LibC.errno(state);
                if (errno == this.abi.eintr()) {
                    return 0;
                }
                throw LibC.failure("poll", this.inputFd, errno);
            }
            if (ready == 0) {
                return this.closed ? -1 : 0;
            }
            final int revents = this.abi.readRevents(pollfd);
            if ((revents & this.abi.pollNval()) != 0) {
                throw new IOException("poll reported invalid file descriptor " + this.inputFd);
            }
            if ((revents & (this.abi.pollIn() | this.abi.pollHup() | this.abi.pollErr())) == 0) {
                return 0;
            }
            if (this.closed) {
                return -1;
            }

            final MemorySegment nativeBuffer = arena.allocate(count);
            final long n = this.libc.read(state, this.inputFd, nativeBuffer, count);
            if (n > 0) {
                MemorySegment.copy(nativeBuffer, JAVA_BYTE, 0, buffer, offset, (int) n);
                return (int) n;
            }
            if (n == 0) {
                return -1;
            }
            final int errno = LibC.errno(state);
            if (errno == this.abi.eintr() || errno == this.abi.eagain()) {
                return 0;
            }
            throw LibC.failure("read", this.inputFd, errno);
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Copies the range once into native memory and calls {@code write} until every byte is
     * accepted, continuing after a partial write and retrying after {@code EINTR}. If the
     * descriptor was switched to non-blocking mode and {@code write} reports {@code EAGAIN}, the
     * call waits in {@code poll} for {@code POLLOUT} instead of spinning. The closed flag is
     * checked once, before any byte is written.</p>
     *
     * @param buffer the array holding the bytes; must not be {@code null}
     * @param offset the index of the first byte to write
     * @param length the number of bytes to write
     * @throws NullPointerException      if {@code buffer} is {@code null}
     * @throws IndexOutOfBoundsException if {@code offset} or {@code length} is negative or
     *                                   {@code offset + length > buffer.length}
     * @throws ClosedChannelException    if the channel is closed
     * @throws IOException               if {@code write} makes no progress, if {@code poll} reports
     *                                   {@code POLLNVAL}, or if {@code write} or {@code poll} fails
     *                                   with any other error, for example after the terminal hung
     *                                   up
     */
    @Override
    @Blocking
    public void write(@NotNull final byte[] buffer, @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
                      @Range(from = 0, to = Integer.MAX_VALUE) final int length) throws IOException {
        Objects.requireNonNull(buffer, "buffer");
        Objects.checkFromIndexSize(offset, length, buffer.length);
        if (this.closed) {
            throw new ClosedChannelException();
        }
        if (length == 0) {
            return;
        }

        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = this.libc.allocateCallState(arena);
            final MemorySegment pollfd = arena.allocate(this.abi.pollfdLayout());
            final MemorySegment nativeBuffer = arena.allocate(length);
            MemorySegment.copy(buffer, offset, nativeBuffer, JAVA_BYTE, 0, length);
            long written = 0;
            while (written < length) {
                final long n = this.libc.write(state, this.outputFd, nativeBuffer.asSlice(written), length - written);
                if (n > 0) {
                    written += n;
                } else if (n == 0) {
                    throw new IOException("write made no progress on file descriptor " + this.outputFd);
                } else {
                    final int errno = LibC.errno(state);
                    if (errno == this.abi.eagain()) {
                        awaitWritable(state, pollfd);
                    } else if (errno != this.abi.eintr()) {
                        throw LibC.failure("write", this.outputFd, errno);
                    }
                }
            }
        }
    }

    /**
     * Waits until the output descriptor can accept more bytes.
     *
     * <p>Reached only when another process switched the shared open file description to
     * non-blocking mode; waiting for {@code POLLOUT} avoids spinning on {@code EAGAIN}. The wait has
     * no timeout and is retried after {@code EINTR}. It also ends on {@code POLLERR} or
     * {@code POLLHUP}, leaving the following {@code write} to report the error.</p>
     *
     * @param state  the call-state segment receiving {@code errno}; must not be {@code null}
     * @param pollfd a native {@code struct pollfd} to reuse for the wait; must not be {@code null}
     * @throws IOException if {@code poll} reports {@code POLLNVAL} or fails with an error other than
     *                     {@code EINTR}
     */
    @Blocking
    private void awaitWritable(@NotNull final MemorySegment state, @NotNull final MemorySegment pollfd)
            throws IOException {
        while (true) {
            this.abi.setPollFd(pollfd, this.outputFd, this.abi.pollOut());
            final int ready = this.libc.poll(state, pollfd, 1, -1);
            if (ready == -1) {
                final int errno = LibC.errno(state);
                if (errno == this.abi.eintr()) {
                    continue;
                }
                throw LibC.failure("poll", this.outputFd, errno);
            }
            if ((this.abi.readRevents(pollfd) & this.abi.pollNval()) != 0) {
                throw new IOException("poll reported invalid file descriptor " + this.outputFd);
            }
            return;
        }
    }
}
