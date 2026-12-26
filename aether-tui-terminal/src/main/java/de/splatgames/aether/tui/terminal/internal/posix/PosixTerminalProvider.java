package de.splatgames.aether.tui.terminal.internal.posix;

import de.splatgames.aether.tui.terminal.RawByteChannel;
import de.splatgames.aether.tui.terminal.RawModeHandle;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.terminal.TerminalCapabilities;
import de.splatgames.aether.tui.terminal.TerminalSize;
import de.splatgames.aether.tui.terminal.internal.CloseActions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.Map;
import java.util.Objects;

import static java.lang.foreign.ValueLayout.JAVA_BYTE;

/**
 * A {@link Terminal} on POSIX file descriptors, parameterized by the C library's ABI.
 *
 * <p>The provider takes the file descriptors and the environment as arguments instead of reading
 * fd 0, fd 1 and {@link System#getenv()} itself, so the whole backend runs in tests against a
 * pseudo terminal. It never closes the descriptors it was given.</p>
 *
 * <p>Raw mode is entered by reading the current settings, applying {@link PosixAbi#makeRaw},
 * writing them with {@code TCSANOW} and reading them back. {@code tcsetattr} reports success when
 * at least one change was applied, so only the read-back proves raw mode is in effect.
 * {@code TCSANOW} keeps input typed before raw mode was entered and never waits for output to
 * drain, which matters on the restore path. Any failure part way puts the captured settings
 * back.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>{@code enterRawMode}, {@code close} and {@link PosixRawModeHandle#close()} are serialized by
 * {@code lock}, which the handle shares. {@code active} is guarded by {@code lock};
 * {@code closed} is written under {@code lock} and volatile so that {@link #size()} can check it
 * without locking. All other fields are immutable.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (PosixTerminalProvider terminal =
 *              PosixTerminalProvider.open(LinuxTermios.INSTANCE, 0, 1, System.getenv())) {
 *     TerminalSize size = terminal.size();
 *     try (RawModeHandle raw = terminal.enterRawMode()) {
 *         byte[] buffer = new byte[16];
 *         int n = terminal.channel().read(buffer, 0, buffer.length, Duration.ofMillis(100));
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see PosixAbi
 * @see PosixRawModeHandle
 * @see PosixRawByteChannel
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class PosixTerminalProvider implements Terminal {

    /** The C library's ABI. */
    @NotNull
    private final PosixAbi abi;

    /** The bindings, linked once in {@link #open} and shared with the channel and the handles. */
    @NotNull
    private final LibC libc;

    /** The descriptor input is read from and whose mode raw mode changes; never closed here. */
    private final int inputFd;

    /** The descriptor output is written to and whose size is reported; never closed here. */
    private final int outputFd;

    /** The capabilities derived from the environment at {@link #open}. */
    @NotNull
    private final TerminalCapabilities capabilities;

    /** The one channel of this terminal, returned by every {@link #channel()} call. */
    @NotNull
    private final PosixRawByteChannel channel;

    /**
     * The lock serializing raw-mode changes and closing; handed to every
     * {@link PosixRawModeHandle} so that terminal and handle share one lock.
     */
    @NotNull
    private final Object lock = new Object();

    /** Whether {@link #close()} has been called; written under {@link #lock}, read without it. */
    private volatile boolean closed;

    /** The open raw-mode handle, or {@code null} when raw mode is not active; guarded by {@link #lock}. */
    @Nullable
    private PosixRawModeHandle active;

    /**
     * Creates an open terminal from already validated arguments; {@link #open} does the checks.
     *
     * @param abi          the C library's ABI; must not be {@code null}
     * @param libc         the linked bindings; must not be {@code null}
     * @param inputFd      the verified input terminal descriptor
     * @param outputFd     the verified output terminal descriptor
     * @param capabilities the capabilities derived from the environment; must not be {@code null}
     */
    private PosixTerminalProvider(@NotNull final PosixAbi abi, @NotNull final LibC libc, final int inputFd,
                                  final int outputFd, @NotNull final TerminalCapabilities capabilities) {
        this.abi = abi;
        this.libc = libc;
        this.inputFd = inputFd;
        this.outputFd = outputFd;
        this.capabilities = capabilities;
        this.channel = new PosixRawByteChannel(libc, abi, inputFd, outputFd);
    }

    /**
     * Opens a terminal on the given file descriptors without changing any terminal state.
     *
     * <p>Both descriptors are checked with {@code isatty}, input first. The environment is read
     * once, through {@link TerminalCapabilities#fromEnvironment(Map)}, and not kept. The same
     * descriptor may be passed for input and output.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * try (PosixTerminalProvider terminal =
     *              PosixTerminalProvider.open(LinuxTermios.INSTANCE, 0, 1, System.getenv())) {
     *     System.out.println(terminal.size());
     * }
     * }</pre>
     *
     * @param abi         the C library's ABI; must not be {@code null}
     * @param inputFd     the descriptor input is read from and whose mode raw mode changes
     * @param outputFd    the descriptor output is written to and whose size is reported
     * @param environment the environment the capabilities are derived from; must not be
     *                    {@code null}
     * @return the open terminal
     * @throws NullPointerException     if {@code abi} or {@code environment} is {@code null}
     * @throws IllegalArgumentException if a file descriptor is negative
     * @throws IOException              if a descriptor is not a terminal; the message names the
     *                                  descriptor and the error number
     * @throws IllegalCallerException   if native access is denied
     */
    @Contract("_, _, _, _ -> new")
    @NotNull
    public static PosixTerminalProvider open(@NotNull final PosixAbi abi,
                                             @Range(from = 0, to = Integer.MAX_VALUE) final int inputFd,
                                             @Range(from = 0, to = Integer.MAX_VALUE) final int outputFd,
                                             @NotNull final Map<String, String> environment)
            throws IOException {
        Objects.requireNonNull(abi, "abi");
        Objects.requireNonNull(environment, "environment");
        if (inputFd < 0) {
            throw new IllegalArgumentException("inputFd must not be negative: " + inputFd);
        }
        if (outputFd < 0) {
            throw new IllegalArgumentException("outputFd must not be negative: " + outputFd);
        }
        final LibC libc = new LibC(abi);
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = libc.allocateCallState(arena);
            requireTerminal(libc, state, inputFd);
            requireTerminal(libc, state, outputFd);
        }
        final TerminalCapabilities capabilities = TerminalCapabilities.fromEnvironment(environment);
        return new PosixTerminalProvider(abi, libc, inputFd, outputFd, capabilities);
    }

    /**
     * Fails unless a descriptor refers to a terminal.
     *
     * @param libc  the bindings; must not be {@code null}
     * @param state the call-state segment receiving {@code errno}; must not be {@code null}
     * @param fd    the descriptor to check
     * @throws IOException if {@code isatty} does not return {@code 1}; the message names the
     *                     descriptor and the captured error number
     */
    private static void requireTerminal(@NotNull final LibC libc, @NotNull final MemorySegment state, final int fd)
            throws IOException {
        if (libc.isatty(state, fd) != 1) {
            throw new IOException(
                    "file descriptor " + fd + " is not a terminal (errno " + LibC.errno(state) + ")");
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Queries {@code ioctl(TIOCGWINSZ)} on the output descriptor on every call. The closed check
     * reads the volatile flag without taking the lock, so a size query never waits for a raw-mode
     * change on another thread.</p>
     *
     * @return a new size read from the output descriptor; never {@code null}
     * @throws IllegalStateException if this terminal is closed
     * @throws IOException           if {@code ioctl(TIOCGWINSZ)} fails, for example after the
     *                               terminal hung up; the message names the call, the descriptor
     *                               and the error number
     */
    @Override
    @NotNull
    public TerminalSize size() throws IOException {
        if (this.closed) {
            throw new IllegalStateException("terminal is closed");
        }
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = this.libc.allocateCallState(arena);
            final MemorySegment winsize = arena.allocate(this.abi.winsizeLayout());
            if (this.libc.ioctl(state, this.outputFd, this.abi.tiocgwinsz(), winsize) == -1) {
                throw LibC.failure("ioctl(TIOCGWINSZ)", this.outputFd, LibC.errno(state));
            }
            return this.abi.readWinsize(winsize);
        }
    }

    /**
     * {@inheritDoc}
     *
     * @return the snapshot taken in {@link #open}; the same instance on every call, also after
     *         {@link #close()}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public TerminalCapabilities capabilities() {
        return this.capabilities;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Under {@code lock}: reads the current settings with {@code tcgetattr}, applies
     * {@link PosixAbi#makeRaw(MemorySegment)}, writes them with {@code tcsetattr(TCSANOW)} and
     * reads them back to verify with {@link PosixAbi#isRaw(MemorySegment)}. If writing or verifying
     * fails, the captured settings are written back and a failure of that restore is attached as
     * suppressed. The returned handle has its shutdown hook registered; if the JVM is already
     * shutting down, the handle is closed again and the {@link IllegalStateException} from the
     * registration is rethrown, with a restore failure attached as suppressed.</p>
     *
     * @return a new {@link PosixRawModeHandle} holding the captured settings
     * @throws IllegalStateException if this terminal is closed, if a handle obtained from it is still
     *                               open, or if the JVM is already shutting down
     * @throws IOException           if {@code tcgetattr} or {@code tcsetattr} fails, or if the read-back
     *                               settings are not raw
     */
    @Override
    @NotNull
    public RawModeHandle enterRawMode() throws IOException {
        synchronized (this.lock) {
            if (this.closed) {
                throw new IllegalStateException("terminal is closed");
            }
            if (this.active != null) {
                throw new IllegalStateException("raw mode is already active");
            }

            final byte[] original;
            try (Arena arena = Arena.ofConfined()) {
                final MemorySegment state = this.libc.allocateCallState(arena);
                final MemorySegment current = arena.allocate(this.abi.termiosLayout());
                if (this.libc.tcgetattr(state, this.inputFd, current) == -1) {
                    throw LibC.failure("tcgetattr", this.inputFd, LibC.errno(state));
                }
                original = current.toArray(JAVA_BYTE);

                this.abi.makeRaw(current);
                if (this.libc.tcsetattr(state, this.inputFd, this.abi.tcsaNow(), current) == -1) {
                    final IOException failure = LibC.failure("tcsetattr", this.inputFd, LibC.errno(state));
                    restoreSuppressing(original, failure);
                    throw failure;
                }

                final MemorySegment readback = arena.allocate(this.abi.termiosLayout());
                final IOException verifyFailure;
                if (this.libc.tcgetattr(state, this.inputFd, readback) == -1) {
                    verifyFailure = LibC.failure("tcgetattr", this.inputFd, LibC.errno(state));
                } else if (!this.abi.isRaw(readback)) {
                    verifyFailure = new IOException(
                            "terminal did not accept raw mode settings on file descriptor " + this.inputFd);
                } else {
                    verifyFailure = null;
                }
                if (verifyFailure != null) {
                    restoreSuppressing(original, verifyFailure);
                    throw verifyFailure;
                }
            }

            final PosixRawModeHandle handle = new PosixRawModeHandle(this.lock, this.libc, this.abi, this.inputFd,
                    original, this);
            try {
                handle.registerShutdownHook();
            } catch (IllegalStateException shutdownInProgress) {
                try {
                    handle.close();
                } catch (UncheckedIOException restoreFailure) {
                    shutdownInProgress.addSuppressed(restoreFailure.getCause());
                }
                throw shutdownInProgress;
            }
            this.active = handle;
            return handle;
        }
    }

    /**
     * Puts the captured settings back after a failed switch.
     *
     * <p>A restore failure must not hide the failure that caused it, so it is attached to
     * {@code primary} as suppressed instead of being thrown.</p>
     *
     * @param original the {@code struct termios} bytes captured before the switch; must not be
     *                 {@code null}
     * @param primary  the failure that made the restore necessary, which receives a restore
     *                 failure as suppressed; must not be {@code null}
     */
    private void restoreSuppressing(@NotNull final byte[] original, @NotNull final Exception primary) {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = this.libc.allocateCallState(arena);
            final MemorySegment termios = arena.allocate(this.abi.termiosLayout());
            MemorySegment.copy(original, 0, termios, JAVA_BYTE, 0, original.length);
            if (this.libc.tcsetattr(state, this.inputFd, this.abi.tcsaNow(), termios) == -1) {
                primary.addSuppressed(LibC.failure("tcsetattr", this.inputFd, LibC.errno(state)));
            }
        }
    }

    /**
     * Forgets the active handle once it has closed. Called by the handle while holding
     * {@code lock}.
     *
     * <p>Only the handle that is still recorded as active is forgotten; a notification from an
     * older handle leaves the current one in place.</p>
     *
     * @param handle the handle that closed; must not be {@code null}
     */
    void rawModeEnded(@NotNull final PosixRawModeHandle handle) {
        synchronized (this.lock) {
            if (this.active == handle) {
                this.active = null;
            }
        }
    }

    /**
     * {@inheritDoc}
     *
     * @return the {@link PosixRawByteChannel} created with this terminal; the same instance on every
     *         call, also after {@link #close()}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public RawByteChannel channel() {
        return this.channel;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Under {@code lock}, the first call runs the action of the active raw-mode handle, if
     * one is set, while the channel is still open. It then sets the closed flag, marks the channel
     * closed and closes the active handle. Both flags are set before the restore is attempted, so
     * a failure of the action or the restore still leaves the terminal and its channel closed. If
     * the action itself closes the terminal, that inner call does the work. The file descriptors
     * are never closed.</p>
     *
     * @throws java.io.UncheckedIOException if restoring the input mode fails; the terminal is
     *                                      closed regardless
     * @throws RuntimeException             if the action of the active handle throws it; a
     *                                      restore failure is attached as suppressed
     */
    @Override
    public void close() {
        synchronized (this.lock) {
            if (this.closed) {
                return;
            }
            final Runnable action = this.active == null ? null : this.active.takeTerminalCloseAction();
            final Throwable actionFailure = action == null ? null : CloseActions.run(action);
            if (!this.closed) {
                this.closed = true;
                this.channel.markClosed();
                if (this.active != null) {
                    try {
                        this.active.close();
                    } catch (UncheckedIOException restoreFailure) {
                        if (actionFailure == null) {
                            throw restoreFailure;
                        }
                        actionFailure.addSuppressed(restoreFailure);
                    }
                }
            }
            CloseActions.rethrow(actionFailure);
        }
    }
}
