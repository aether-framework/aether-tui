package de.splatgames.aether.tui.terminal.internal.windows;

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

/**
 * The raw-mode handle of a Windows console: owner of the restore path and of the shutdown hook.
 *
 * <p>Raw mode changes two console modes, so the handle captures both: the input mode before VT
 * input replaced processed, line and echo input, and the output mode before
 * {@code DISABLE_NEWLINE_AUTO_RETURN} was set. Both are plain {@code int}s, so the restore can run
 * on any thread without sharing native memory.</p>
 *
 * <h2>Lifecycle</h2>
 * <ol>
 *   <li>{@link WindowsTerminalProvider#enterRawMode()} switches both modes and creates the handle
 *       with the modes it captured;</li>
 *   <li>the provider calls {@link #registerShutdownHook()}, so the modes are restored if the JVM
 *       exits while the handle is open;</li>
 *   <li>the first {@link #close()} - by the caller, by {@link WindowsTerminalProvider#close()} or by
 *       the hook - writes both captured modes back, removes the hook unless it runs on the hook
 *       thread, and tells the provider that raw mode ended.</li>
 * </ol>
 *
 * <p>Input that is still in the console's input buffer when raw mode ends is not discarded.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>The handle uses the lock of the {@link WindowsTerminalProvider} that created it rather than one
 * of its own. With two locks, {@link WindowsTerminalProvider#close()} (terminal lock, then handle
 * lock) and a shutdown hook closing the handle (handle lock, then terminal lock through
 * {@link WindowsTerminalProvider#rawModeEnded}) could deadlock. With one lock the restore happens
 * exactly once, whichever thread gets there first.</p>
 *
 * <p>{@code closed} and {@code hook} are guarded by that lock.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (WindowsTerminalProvider terminal = WindowsTerminalProvider.openStandardHandles(System.getenv());
 *      RawModeHandle raw = terminal.enterRawMode()) {
 *     // raw is a WindowsRawModeHandle; closing it restores both console modes
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see WindowsTerminalProvider#enterRawMode()
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class WindowsRawModeHandle implements RawModeHandle {

    /** The owning terminal's lock, shared so that handle and terminal cannot deadlock each other. */
    @NotNull
    private final Object lock;

    /** The bindings used for the restoring {@code SetConsoleMode} calls. */
    @NotNull
    private final Kernel32 kernel32;

    /** The console input handle whose mode is restored; never closed here. */
    @NotNull
    private final MemorySegment inputHandle;

    /** The console output handle whose mode is restored; never closed here. */
    @NotNull
    private final MemorySegment outputHandle;

    /** The input mode captured before raw mode was entered. */
    private final int originalInputMode;

    /** The output mode captured before raw mode was entered. */
    private final int originalOutputMode;

    /** The terminal notified through {@link WindowsTerminalProvider#rawModeEnded} when this handle closes. */
    @NotNull
    private final WindowsTerminalProvider owner;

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
     * Creates an open handle; the caller has already switched the console to raw mode.
     *
     * <p>No shutdown hook is registered yet; the creator calls {@link #registerShutdownHook()}
     * separately so that it can close the handle again if registration fails.</p>
     *
     * @param lock               the owning terminal's lock; must not be {@code null}
     * @param kernel32           the bindings; must not be {@code null}
     * @param inputHandle        the console input handle; must not be {@code null}
     * @param outputHandle       the console output handle; must not be {@code null}
     * @param originalInputMode  the input mode to restore
     * @param originalOutputMode the output mode to restore
     * @param owner              the terminal notified when the handle closes; must not be
     *                           {@code null}
     * @throws NullPointerException if any reference argument is {@code null}
     */
    WindowsRawModeHandle(@NotNull final Object lock, @NotNull final Kernel32 kernel32,
                         @NotNull final MemorySegment inputHandle, @NotNull final MemorySegment outputHandle,
                         final int originalInputMode, final int originalOutputMode,
                         @NotNull final WindowsTerminalProvider owner) {
        this.lock = Objects.requireNonNull(lock, "lock");
        this.kernel32 = Objects.requireNonNull(kernel32, "kernel32");
        this.inputHandle = Objects.requireNonNull(inputHandle, "inputHandle");
        this.outputHandle = Objects.requireNonNull(outputHandle, "outputHandle");
        this.originalInputMode = originalInputMode;
        this.originalOutputMode = originalOutputMode;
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
     * input mode and then the captured output mode back with {@code SetConsoleMode} - the second is
     * attempted even if the first fails - removes the shutdown hook unless this call is running on
     * the hook thread itself (or the JVM is already shutting down), and then calls
     * {@link WindowsTerminalProvider#rawModeEnded} so the terminal accepts a new raw-mode request. A
     * restore failure is thrown only after those steps, so it never leaves the hook or the
     * terminal's bookkeeping behind.</p>
     *
     * @throws UncheckedIOException if a {@code SetConsoleMode} call fails; its cause is the first
     *                              failure, with a failure of the second restore attached as
     *                              suppressed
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
                final MemorySegment state = this.kernel32.allocateCallState(arena);
                if (this.kernel32.setConsoleMode(state, this.inputHandle, this.originalInputMode) == 0) {
                    failure = Kernel32.failure("SetConsoleMode", "input", this.kernel32.lastError(state));
                }
                if (this.kernel32.setConsoleMode(state, this.outputHandle, this.originalOutputMode) == 0) {
                    final IOException outputFailure =
                            Kernel32.failure("SetConsoleMode", "output", this.kernel32.lastError(state));
                    if (failure == null) {
                        failure = outputFailure;
                    } else {
                        failure.addSuppressed(outputFailure);
                    }
                }
            }

            if (this.hook != null && Thread.currentThread() != this.hook) {
                try {
                    Runtime.getRuntime().removeShutdownHook(this.hook);
                } catch (IllegalStateException shutdownInProgress) {
                    // The JVM is already shutting down and will run the hook, which finds this
                    // handle closed and returns without touching the console.
                }
            }

            this.owner.rawModeEnded(this);

            if (failure != null) {
                throw new UncheckedIOException(failure);
            }
        }
    }
}
