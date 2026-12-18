package de.splatgames.aether.tui.terminal.internal.windows;

import de.splatgames.aether.tui.terminal.RawByteChannel;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.NonBlocking;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.channels.ClosedChannelException;
import java.time.Duration;
import java.util.Objects;
import java.util.OptionalInt;

import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/**
 * The byte channel of a Windows console, reading key records from the console input handle and
 * writing bytes to the console output handle.
 *
 * <p>Input is read with {@code ReadConsoleInputW}, not {@code ReadFile}: a file read cannot be
 * bounded by a timeout, and the console's UTF-8 input support is incomplete, while UTF-16 key
 * records translate losslessly. Every read waits in {@code WaitForSingleObject} on the input
 * handle, asks how many records are available and only then reads at most that many, so a read
 * never blocks longer than its timeout. The records are transcoded to UTF-8 by a
 * {@link KeyRecordTranscoder}; bytes that did not fit into the caller's buffer are returned by the
 * next read without waiting.</p>
 *
 * <p>Output is written with {@code WriteFile}. The terminal switches the console output code page
 * to UTF-8 while it is open, and the console completes a UTF-8 sequence split across two writes
 * itself, so nothing is buffered in Java.</p>
 *
 * <h2>Differences From a POSIX Terminal</h2>
 * <ul>
 *   <li>Key records are delivered as they arrive in every input mode; outside raw mode there is no
 *       line discipline, so input is not held back until a line is complete. Keys without a
 *       character, such as arrows outside raw mode, deliver nothing.</li>
 *   <li>A read never reports end of input: a console does not hang up. {@code -1} means the
 *       channel is closed.</li>
 *   <li>Records other than key presses (focus, menu, mouse, window buffer size, key releases) are
 *       consumed and discarded; a read that received only such records returns {@code 0}. The
 *       terminal size is observed by polling {@code Terminal.size()}.</li>
 *   <li>If another process attached to the same console removes records between the count and the
 *       read, {@code ReadConsoleInputW} blocks until new input arrives.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>{@code closed} is a volatile flag set once by {@link #markClosed()} from any thread. Reads
 * hold {@code readLock} for their whole duration, which protects the transcoder state when
 * consecutive reads run on different threads; writes take no lock. One thread may read and one
 * thread may write at a time. Native memory is allocated in a confined arena per call.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (WindowsTerminalProvider terminal = WindowsTerminalProvider.openStandardHandles(System.getenv());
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
 * @see WindowsTerminalProvider#channel()
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class WindowsRawByteChannel implements RawByteChannel {

    /** The most bytes a single read stores, as the channel contract allows. */
    static final int MAX_READ = 1 << 16;

    /** The most records a single read requests, bounding the native buffer a call allocates. */
    static final int MAX_RECORDS = 4096;

    /** The bindings for waiting, reading records and writing. */
    @NotNull
    private final Kernel32 kernel32;

    /** The console input handle; never closed by this channel. */
    @NotNull
    private final MemorySegment inputHandle;

    /** The console output handle; never closed by this channel. */
    @NotNull
    private final MemorySegment outputHandle;

    /**
     * Whether the channel is closed; volatile because {@link #markClosed()} and the I/O calls run
     * on different threads and writes hold no lock.
     */
    private volatile boolean closed;

    /** The lock held by every read, guarding {@link #transcoder}. */
    @NotNull
    private final Object readLock = new Object();

    /** The decoding state carried from one read to the next; guarded by {@link #readLock}. */
    @NotNull
    private final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();

    /**
     * Creates a channel over two console handles, which it never closes.
     *
     * <p>The handles are not checked here; the terminal that creates the channel has already
     * verified that both are console handles.</p>
     *
     * @param kernel32     the bindings; must not be {@code null}
     * @param inputHandle  the console input handle; must not be {@code null}
     * @param outputHandle the console output handle; must not be {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    WindowsRawByteChannel(@NotNull final Kernel32 kernel32, @NotNull final MemorySegment inputHandle,
                          @NotNull final MemorySegment outputHandle) {
        this.kernel32 = Objects.requireNonNull(kernel32, "kernel32");
        this.inputHandle = Objects.requireNonNull(inputHandle, "inputHandle");
        this.outputHandle = Objects.requireNonNull(outputHandle, "outputHandle");
    }

    /**
     * Marks the channel closed: later reads return {@code -1} and later writes throw
     * {@link ClosedChannelException}. Idempotent.
     *
     * <p>A read already waiting in {@code WaitForSingleObject} is not woken; it observes the flag
     * when its wait ends. Bytes still pending from an earlier read are never delivered.</p>
     */
    @NonBlocking
    void markClosed() {
        this.closed = true;
    }

    /**
     * Checks the argument contract of {@link #read(byte[], int, int, Duration)} that does not
     * depend on the channel's state, in the order the checks are made.
     *
     * <p>Kept separate from {@link #read(byte[], int, int, Duration)} so the check order is
     * verifiable without a console: none of it touches native memory or a console handle.</p>
     *
     * @param buffer  the array that receives the bytes; must not be {@code null}
     * @param offset  the index in {@code buffer} at which the first byte is stored
     * @param length  the maximum number of bytes to store
     * @param timeout the longest time to wait for the first byte; must not be {@code null} or
     *                negative
     * @throws NullPointerException      if {@code buffer} is {@code null}, checked before
     *                                   {@code timeout}
     * @throws IndexOutOfBoundsException if {@code offset} or {@code length} is negative or
     *                                   {@code offset + length > buffer.length}
     * @throws IllegalArgumentException  if {@code timeout} is negative
     */
    static void checkReadArguments(@NotNull final byte[] buffer,
                                   @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
                                   @Range(from = 0, to = Integer.MAX_VALUE) final int length,
                                   @NotNull final Duration timeout) {
        Objects.requireNonNull(buffer, "buffer");
        Objects.requireNonNull(timeout, "timeout");
        Objects.checkFromIndexSize(offset, length, buffer.length);
        if (timeout.isNegative()) {
            throw new IllegalArgumentException("timeout must not be negative: " + timeout);
        }
    }

    /**
     * Resolves everything {@link #read(byte[], int, int, Duration)} can return without a console
     * call, in the order the conditions are checked: the closed flag, an empty request, and bytes
     * still pending from an earlier read.
     *
     * <p>Kept separate from {@link #read(byte[], int, int, Duration)} so this order is verifiable
     * without a console: it touches only the arguments, the closed flag and the transcoder, never
     * {@link #kernel32}. Draining {@code transcoder} is a side effect on a successful pending-bytes
     * result, exactly as a direct call from {@code read} would be.</p>
     *
     * @param closed     whether the channel has already been marked closed
     * @param buffer     the array that receives the bytes; must not be {@code null}
     * @param offset     the index in {@code buffer} at which the first byte is stored
     * @param length     the maximum number of bytes to store
     * @param transcoder the decoder holding bytes pending from an earlier read; must not be
     *                   {@code null}
     * @return {@code -1} if {@code closed}, {@code 0} if {@code length} is zero, the result of
     *         draining {@code transcoder} if bytes are pending, or empty if a console call is
     *         needed
     * @throws NullPointerException if {@code buffer} or {@code transcoder} is {@code null}
     */
    @NotNull
    static OptionalInt earlyReadResult(final boolean closed, @NotNull final byte[] buffer,
                                       @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
                                       @Range(from = 0, to = Integer.MAX_VALUE) final int length,
                                       @NotNull final KeyRecordTranscoder transcoder) {
        Objects.requireNonNull(buffer, "buffer");
        Objects.requireNonNull(transcoder, "transcoder");
        if (closed) {
            return OptionalInt.of(-1);
        }
        if (length == 0) {
            return OptionalInt.of(0);
        }
        final int count = Math.min(length, MAX_READ);
        if (transcoder.hasPending()) {
            return OptionalInt.of(transcoder.drain(buffer, offset, count));
        }
        return OptionalInt.empty();
    }

    /**
     * {@inheritDoc}
     *
     * <p>After the argument checks, the call takes the read lock. If decoded bytes are still
     * pending from an earlier read, they are returned without any console call. Otherwise the call
     * waits in {@code WaitForSingleObject} with the timeout rounded up to whole milliseconds, asks
     * {@code GetNumberOfConsoleInputEvents} how many records are available, reads at most
     * {@code min(available, min(length, 65536), 4096)} of them with {@code ReadConsoleInputW},
     * decodes them and returns as many decoded bytes as fit. The closed flag is checked before the
     * wait, after a wait that timed out, and after a signaled wait, so records that arrive after
     * {@link #markClosed()} stay in the console. Every call performs at most one wait and one read;
     * a read that consumed only records without characters returns {@code 0}.</p>
     *
     * @param buffer  the array that receives the bytes; must not be {@code null}
     * @param offset  the index in {@code buffer} at which the first byte is stored
     * @param length  the maximum number of bytes to store
     * @param timeout the longest time to wait for the first byte; must not be {@code null} or
     *                negative
     * @return the number of bytes stored (at least 1), {@code 0} if nothing was read, or
     *         {@code -1} when the channel is closed
     * @throws NullPointerException      if {@code buffer} or {@code timeout} is {@code null}
     * @throws IndexOutOfBoundsException if {@code offset} or {@code length} is negative or
     *                                   {@code offset + length > buffer.length}
     * @throws IllegalArgumentException  if {@code timeout} is negative
     * @throws IOException               if {@code WaitForSingleObject},
     *                                   {@code GetNumberOfConsoleInputEvents} or
     *                                   {@code ReadConsoleInputW} fails, if the wait returns an
     *                                   unexpected value, or if the console reports more records
     *                                   than requested
     */
    @Override
    @Blocking
    @Range(from = -1, to = MAX_READ)
    public int read(@NotNull final byte[] buffer,
                    @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
                    @Range(from = 0, to = Integer.MAX_VALUE) final int length,
                    @NotNull final Duration timeout)
            throws IOException {
        checkReadArguments(buffer, offset, length, timeout);
        synchronized (this.readLock) {
            final OptionalInt early = earlyReadResult(this.closed, buffer, offset, length, this.transcoder);
            if (early.isPresent()) {
                return early.getAsInt();
            }
            final int count = Math.min(length, MAX_READ);

            try (Arena arena = Arena.ofConfined()) {
                final MemorySegment state = this.kernel32.allocateCallState(arena);
                final int waited = this.kernel32.waitForSingleObject(state, this.inputHandle,
                        WindowsConsole.toWaitMillis(timeout));
                if (waited == WindowsConsole.WAIT_TIMEOUT) {
                    return this.closed ? -1 : 0;
                }
                if (waited == WindowsConsole.WAIT_FAILED) {
                    throw Kernel32.failure("WaitForSingleObject", "input", this.kernel32.lastError(state));
                }
                if (waited != WindowsConsole.WAIT_OBJECT_0) {
                    throw new IOException("WaitForSingleObject returned unexpected value 0x"
                            + Integer.toHexString(waited) + " on the console input handle");
                }
                if (this.closed) {
                    return -1;
                }

                final MemorySegment countOut = arena.allocate(JAVA_INT);
                if (this.kernel32.getNumberOfConsoleInputEvents(state, this.inputHandle, countOut) == 0) {
                    throw Kernel32.failure("GetNumberOfConsoleInputEvents", "input", this.kernel32.lastError(state));
                }
                final long available = Integer.toUnsignedLong(countOut.get(JAVA_INT, 0));
                if (available == 0) {
                    return 0;
                }

                final int request = (int) Math.min(available, Math.min(count, MAX_RECORDS));
                final MemorySegment records = arena.allocate(WindowsConsole.INPUT_RECORD, request);
                final MemorySegment readOut = arena.allocate(JAVA_INT);
                if (this.kernel32.readConsoleInputW(state, this.inputHandle, records, request, readOut) == 0) {
                    throw Kernel32.failure("ReadConsoleInputW", "input", this.kernel32.lastError(state));
                }
                final long got = Integer.toUnsignedLong(readOut.get(JAVA_INT, 0));
                if (got > request) {
                    throw new IOException("ReadConsoleInputW reported " + got + " records for a buffer of "
                            + request);
                }
                this.transcoder.decode(records, (int) got);
                return this.transcoder.drain(buffer, offset, count);
            }
        }
    }

    /**
     * Checks the argument contract of {@link #write(byte[], int, int)} that does not depend on the
     * channel's state.
     *
     * <p>Kept separate from {@link #write(byte[], int, int)} so the check is verifiable without a
     * console: none of it touches native memory or a console handle.</p>
     *
     * @param buffer the array holding the bytes; must not be {@code null}
     * @param offset the index of the first byte to write
     * @param length the number of bytes to write
     * @throws NullPointerException      if {@code buffer} is {@code null}
     * @throws IndexOutOfBoundsException if {@code offset} or {@code length} is negative or
     *                                   {@code offset + length > buffer.length}
     */
    static void checkWriteArguments(@NotNull final byte[] buffer,
                                    @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
                                    @Range(from = 0, to = Integer.MAX_VALUE) final int length) {
        Objects.requireNonNull(buffer, "buffer");
        Objects.checkFromIndexSize(offset, length, buffer.length);
    }

    /**
     * Rejects a write on an already closed channel.
     *
     * <p>Kept separate from {@link #write(byte[], int, int)} so this check is verifiable without a
     * console: it touches only the closed flag, never {@link #kernel32}.</p>
     *
     * @param closed whether the channel has already been marked closed
     * @throws ClosedChannelException if {@code closed} is {@code true}
     */
    static void checkWritable(final boolean closed) throws ClosedChannelException {
        if (closed) {
            throw new ClosedChannelException();
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Copies the range once into native memory and calls {@code WriteFile} until every byte is
     * accepted, continuing after a partial write. The closed flag is checked once, before any byte
     * is written. While the user selects text in a console window, the console holds output back
     * and the call blocks until the selection ends.</p>
     *
     * @param buffer the array holding the bytes; must not be {@code null}
     * @param offset the index of the first byte to write
     * @param length the number of bytes to write
     * @throws NullPointerException      if {@code buffer} is {@code null}
     * @throws IndexOutOfBoundsException if {@code offset} or {@code length} is negative or
     *                                   {@code offset + length > buffer.length}
     * @throws ClosedChannelException    if the channel is closed
     * @throws IOException               if {@code WriteFile} fails, reports no progress, or reports
     *                                   more bytes written than requested
     */
    @Override
    @Blocking
    public void write(@NotNull final byte[] buffer, @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
                      @Range(from = 0, to = Integer.MAX_VALUE) final int length) throws IOException {
        checkWriteArguments(buffer, offset, length);
        checkWritable(this.closed);
        if (length == 0) {
            return;
        }

        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = this.kernel32.allocateCallState(arena);
            final MemorySegment writtenOut = arena.allocate(JAVA_INT);
            final MemorySegment nativeBuffer = arena.allocate(length);
            MemorySegment.copy(buffer, offset, nativeBuffer, JAVA_BYTE, 0, length);
            long written = 0;
            while (written < length) {
                final long remaining = length - written;
                if (this.kernel32.writeFile(state, this.outputHandle, nativeBuffer.asSlice(written), (int) remaining,
                        writtenOut) == 0) {
                    throw Kernel32.failure("WriteFile", "output", this.kernel32.lastError(state));
                }
                final long accepted = Integer.toUnsignedLong(writtenOut.get(JAVA_INT, 0));
                if (accepted == 0) {
                    throw new IOException("WriteFile made no progress on the console output handle");
                }
                if (accepted > remaining) {
                    throw new IOException("WriteFile reported " + accepted + " bytes written of " + remaining);
                }
                written += accepted;
            }
        }
    }
}
