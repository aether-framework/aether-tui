package de.splatgames.aether.tui.terminal.internal.posix;

import de.splatgames.aether.tui.terminal.RawModeHandle;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.Objects;

import static java.lang.foreign.ValueLayout.JAVA_BYTE;

/**
 * The raw-mode handle of a POSIX terminal: owner of the restore path and of the shutdown hook.
 *
 * <p>The captured {@code struct termios} is held as a heap byte array, not as native memory, so
 * that the restore can run on any thread (a shutdown hook, the thread closing the terminal, the
 * thread that entered raw mode) without sharing an arena between threads.</p>
 *
 * <h2>Lifecycle</h2>
 * <ol>
 *   <li>{@link PosixTerminalProvider#enterRawMode()} switches the terminal and creates the handle
 *       with the settings it captured;</li>
 *   <li>the provider calls {@link #registerShutdownHook()}, so the settings are restored if the
 *       JVM exits while the handle is open;</li>
 *   <li>the first {@link #close()} - by the caller, by {@link PosixTerminalProvider#close()} or by
 *       the hook - writes the captured settings back, removes the hook unless it runs on the hook
 *       thread, and tells the provider that raw mode ended.</li>
 * </ol>
 *
 * <h2>Thread Safety</h2>
 * <p>The handle uses the lock of the {@link PosixTerminalProvider} that created it rather than one
 * of its own. With two locks, {@link PosixTerminalProvider#close()} (terminal lock, then handle
 * lock) and a shutdown hook closing the handle (handle lock, then terminal lock through
 * {@link PosixTerminalProvider#rawModeEnded}) could deadlock. With one lock the restore happens
 * exactly once, whichever thread gets there first.</p>
 *
 * <p>{@code closed} and {@code hook} are guarded by that lock.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (Terminal terminal = PosixTerminalProvider.open(LinuxTermios.INSTANCE, 0, 1, System.getenv());
 *      RawModeHandle raw = terminal.enterRawMode()) {
 *     // raw is a PosixRawModeHandle; closing it restores the captured settings
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see PosixTerminalProvider#enterRawMode()
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class PosixRawModeHandle implements RawModeHandle {

    /** The owning terminal's lock, shared so that handle and terminal cannot deadlock each other. */
    @NotNull
    private final Object lock;

    /** The bindings used for the restoring {@code tcsetattr}. */
    @NotNull
    private final LibC libc;

    /** The platform facts: the {@code struct termios} layout and {@code TCSANOW}. */
    @NotNull
    private final PosixAbi abi;

    /** The input file descriptor whose mode is restored. */
    private final int fd;

    /** A private copy of the {@code struct termios} bytes captured before raw mode was entered. */
    @NotNull
    private final byte[] originalTermios;

    /** The terminal notified through {@link PosixTerminalProvider#rawModeEnded} when this handle closes. */
    @NotNull
    private final PosixTerminalProvider owner;

    /** Whether {@link #close()} has been called; guarded by {@link #lock}. */
    private boolean closed;

    /** The registered shutdown hook, or {@code null} before registration; guarded by {@link #lock}. */
    @Nullable
    private Thread hook;

    /**
     * The action the owning terminal's {@code close()} runs before it closes this handle, or
     * {@code null} if none is set or it was taken; guarded by {@link #lock}.
     */
    @Nullable
    private Runnable terminalCloseAction;

    /**
     * Creates an open handle; the caller has already switched the terminal to raw mode.
     *
     * <p>No shutdown hook is registered yet; the creator calls {@link #registerShutdownHook()}
     * separately so that it can close the handle again if registration fails.</p>
     *
     * @param lock            the owning terminal's lock; must not be {@code null}
     * @param libc            the bindings; must not be {@code null}
     * @param abi             the platform facts; must not be {@code null}
     * @param fd              the input file descriptor whose mode is restored
     * @param originalTermios the captured {@code struct termios} bytes; copied; must not be
     *                        {@code null}
     * @param owner           the terminal notified when the handle closes; must not be {@code null}
     * @throws NullPointerException if any reference argument is {@code null}
     */
    PosixRawModeHandle(@NotNull final Object lock, @NotNull final LibC libc, @NotNull final PosixAbi abi,
                       final int fd, @NotNull final byte[] originalTermios,
                       @NotNull final PosixTerminalProvider owner) {
        this.lock = Objects.requireNonNull(lock, "lock");
        this.libc = Objects.requireNonNull(libc, "libc");
        this.abi = Objects.requireNonNull(abi, "abi");
        this.fd = fd;
        this.originalTermios = Objects.requireNonNull(originalTermios, "originalTermios").clone();
        this.owner = Objects.requireNonNull(owner, "owner");
    }

    /**
     * Registers a shutdown hook that closes this handle if the JVM exits while it is open.
     *
     * <p>The hook is an unstarted platform thread named {@code aether-tui-terminal-restore} whose
     * body is {@link #close()}.</p>
     *
     * @throws IllegalStateException if the JVM is already shutting down
     */
    void registerShutdownHook() {
        synchronized (this.lock) {
            final Thread thread = Thread.ofPlatform()
                    .name("aether-tui-terminal-restore")
                    .unstarted(this::close);
            Runtime.getRuntime().addShutdownHook(thread);
            this.hook = thread;
        }
    }

    /**
     * Returns the registered shutdown hook thread.
     *
     * <p>The hook stays referenced after {@link #close()} removed it, so a caller can check that it
     * is no longer registered.</p>
     *
     * @return the hook, or {@code null} if none was registered
     */
    @VisibleForTesting
    @Nullable
    Thread shutdownHook() {
        synchronized (this.lock) {
            return this.hook;
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>The action is stored under {@code lock} and taken by the owning terminal's
     * {@code close()} through {@link #takeTerminalCloseAction()}. A call after this handle was
     * closed has no effect.</p>
     *
     * @param action the action to run; must not be {@code null}
     * @throws NullPointerException if {@code action} is {@code null}
     */
    @Override
    public void beforeTerminalClose(@NotNull final Runnable action) {
        Objects.requireNonNull(action, "action");
        synchronized (this.lock) {
            if (!this.closed) {
                this.terminalCloseAction = action;
            }
        }
    }

    /**
     * Removes and returns the action set with {@link #beforeTerminalClose(Runnable)}, so that it
     * runs at most once.
     *
     * @return the action, or {@code null} if none is set, it was already taken or the handle is
     *         closed
     */
    @Nullable
    Runnable takeTerminalCloseAction() {
        synchronized (this.lock) {
            final Runnable action = this.terminalCloseAction;
            this.terminalCloseAction = null;
            return action;
        }
    }

    /**
     * Tells whether {@link #close()} has been called.
     *
     * @return {@code true} once closed, also when the restore failed
     */
    @VisibleForTesting
    boolean isClosed() {
        synchronized (this.lock) {
            return this.closed;
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Under the terminal's lock, the first call marks the handle closed, writes the captured
     * settings back with {@code tcsetattr(TCSANOW)}, removes the shutdown hook unless this call is
     * running on the hook thread itself (or the JVM is already shutting down), and then calls
     * {@link PosixTerminalProvider#rawModeEnded} so the terminal accepts a new raw-mode request.
     * A restore failure is thrown only after those steps, so it never leaves the hook or the
     * terminal's bookkeeping behind.</p>
     *
     * @throws UncheckedIOException if {@code tcsetattr} fails; its cause is the {@link IOException}
     *                              from {@link LibC#failure(String, int, int)}
     */
    @Override
    public void close() {
        synchronized (this.lock) {
            if (this.closed) {
                return;
            }
            this.closed = true;
            this.terminalCloseAction = null;

            IOException failure = null;
            try (Arena arena = Arena.ofConfined()) {
                final MemorySegment state = this.libc.allocateCallState(arena);
                final MemorySegment termios = arena.allocate(this.abi.termiosLayout());
                MemorySegment.copy(this.originalTermios, 0, termios, JAVA_BYTE, 0, this.originalTermios.length);
                if (this.libc.tcsetattr(state, this.fd, this.abi.tcsaNow(), termios) == -1) {
                    failure = LibC.failure("tcsetattr", this.fd, LibC.errno(state));
                }
            }

            if (this.hook != null && Thread.currentThread() != this.hook) {
                try {
                    Runtime.getRuntime().removeShutdownHook(this.hook);
                } catch (IllegalStateException shutdownInProgress) {
                    // The JVM is already shutting down and will run the hook, which finds this
                    // handle closed and returns without touching the terminal.
                }
            }

            this.owner.rawModeEnded(this);

            if (failure != null) {
                throw new UncheckedIOException(failure);
            }
        }
    }
}
