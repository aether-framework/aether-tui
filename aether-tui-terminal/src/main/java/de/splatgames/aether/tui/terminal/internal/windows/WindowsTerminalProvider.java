package de.splatgames.aether.tui.terminal.internal.windows;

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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.Map;
import java.util.Objects;

import static java.lang.foreign.ValueLayout.JAVA_INT;

/**
 * A {@link Terminal} on a Windows 10 or 11 console, reached through its input and output handles.
 *
 * <p>The provider speaks VT sequences to the console, as on every other platform, so opening it
 * prepares the output side: VT processing (with processed output) is switched on and the output
 * code page is set to UTF-8, each only if it is not already in effect. {@link #close()} undoes
 * exactly what opening changed. A console that rejects VT processing, such as the legacy console
 * of older Windows versions, cannot host the terminal and {@link #open} fails with an
 * {@link IOException}, leaving the console as it was.</p>
 *
 * <p>Raw mode changes the input mode (VT input on; processed, line and echo input off) and sets
 * {@code DISABLE_NEWLINE_AUTO_RETURN} on the output mode, then reads both back to verify. Any
 * failure part way puts the captured modes back; this includes a failed {@code SetConsoleMode} on
 * the input handle, which the console may already have applied. Mouse input and quick edit are
 * left as the user configured them.</p>
 *
 * <p>The provider takes its handles and environment as arguments, so tests can run it on
 * {@code CONIN$} and {@code CONOUT$}. It never closes the handles it was given. The size is the
 * visible window of the screen buffer; a window resize is observed by polling {@link #size()}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>{@code enterRawMode}, {@code close} and {@link WindowsRawModeHandle#close()} are serialized by
 * {@code lock}, which the handle shares. {@code active} is guarded by {@code lock}; {@code closed}
 * is written under {@code lock} and volatile so that {@link #size()} can check it without locking.
 * All other fields are immutable.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (WindowsTerminalProvider terminal = WindowsTerminalProvider.openStandardHandles(System.getenv())) {
 *     TerminalSize size = terminal.size();
 *     try (RawModeHandle raw = terminal.enterRawMode()) {
 *         byte[] buffer = new byte[16];
 *         int n = terminal.channel().read(buffer, 0, buffer.length, Duration.ofMillis(100));
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see WindowsRawModeHandle
 * @see WindowsRawByteChannel
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class WindowsTerminalProvider implements Terminal {

    /** The bindings, linked once when opening and shared with the channel and the handles. */
    @NotNull
    private final Kernel32 kernel32;

    /** The console input handle whose mode raw mode changes; never closed here. */
    @NotNull
    private final MemorySegment inputHandle;

    /** The console output handle written to and whose size is reported; never closed here. */
    @NotNull
    private final MemorySegment outputHandle;

    /** The capabilities derived from the environment when opening. */
    @NotNull
    private final TerminalCapabilities capabilities;

    /** The one channel of this terminal, returned by every {@link #channel()} call. */
    @NotNull
    private final WindowsRawByteChannel channel;

    /**
     * The lock serializing raw-mode changes and closing; handed to every
     * {@link WindowsRawModeHandle} so that terminal and handle share one lock.
     */
    @NotNull
    private final Object lock = new Object();

    /** Whether {@link #close()} has been called; written under {@link #lock}, read without it. */
    private volatile boolean closed;

    /** The open raw-mode handle, or {@code null} when raw mode is not active; guarded by {@link #lock}. */
    @Nullable
    private WindowsRawModeHandle active;

    /** The output mode read when opening, written back by {@link #close()} if it was changed. */
    private final int originalOutputMode;

    /** Whether opening switched the output mode to VT processing. */
    private final boolean outputModeChanged;

    /** The output code page read when opening, written back by {@link #close()} if it was changed. */
    private final int originalCodePage;

    /** Whether opening switched the output code page to UTF-8. */
    private final boolean codePageChanged;

    /**
     * Creates an open terminal from already validated and prepared state; {@link #open} does the
     * checks and the console changes.
     *
     * @param kernel32           the linked bindings; must not be {@code null}
     * @param inputHandle        the verified console input handle; must not be {@code null}
     * @param outputHandle       the verified console output handle; must not be {@code null}
     * @param capabilities       the capabilities derived from the environment; must not be
     *                           {@code null}
     * @param originalOutputMode the output mode read before opening
     * @param outputModeChanged  whether opening changed the output mode
     * @param originalCodePage   the output code page read before opening
     * @param codePageChanged    whether opening changed the output code page
     */
    private WindowsTerminalProvider(@NotNull final Kernel32 kernel32, @NotNull final MemorySegment inputHandle,
                                    @NotNull final MemorySegment outputHandle,
                                    @NotNull final TerminalCapabilities capabilities,
                                    final int originalOutputMode, final boolean outputModeChanged,
                                    final int originalCodePage, final boolean codePageChanged) {
        this.kernel32 = kernel32;
        this.inputHandle = inputHandle;
        this.outputHandle = outputHandle;
        this.capabilities = capabilities;
        this.originalOutputMode = originalOutputMode;
        this.outputModeChanged = outputModeChanged;
        this.originalCodePage = originalCodePage;
        this.codePageChanged = codePageChanged;
        this.channel = new WindowsRawByteChannel(kernel32, inputHandle, outputHandle);
    }

    /**
     * Opens a terminal on the process's standard input and standard output console handles.
     *
     * <p>Links the {@code kernel32.dll} bindings, obtains the handles with {@code GetStdHandle} and
     * continues as {@link #open} does. The handles returned by {@code GetStdHandle} belong to the
     * process and are never closed.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * try (WindowsTerminalProvider terminal = WindowsTerminalProvider.openStandardHandles(System.getenv())) {
     *     System.out.println(terminal.size());
     * } catch (IOException notAConsole) {
     *     System.err.println(notAConsole.getMessage());
     * }
     * }</pre>
     *
     * @param environment the environment the capabilities are derived from; must not be
     *                    {@code null}
     * @return the open terminal
     * @throws NullPointerException     if {@code environment} is {@code null}
     * @throws IllegalArgumentException if not running on Windows
     * @throws IOException              if a standard handle is missing or not a console, or if the
     *                                  console does not accept virtual terminal output or the UTF-8
     *                                  output code page; the console is left unchanged
     * @throws IllegalCallerException   if native access is denied
     */
    @Contract("_ -> new")
    @NotNull
    public static WindowsTerminalProvider openStandardHandles(@NotNull final Map<String, String> environment)
            throws IOException {
        Objects.requireNonNull(environment, "environment");
        final Kernel32 kernel32 = new Kernel32();
        final MemorySegment input;
        final MemorySegment output;
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = kernel32.allocateCallState(arena);
            input = kernel32.getStdHandle(state, WindowsConsole.STD_INPUT_HANDLE);
            output = kernel32.getStdHandle(state, WindowsConsole.STD_OUTPUT_HANDLE);
        }
        return open(kernel32, input, output, environment);
    }

    /**
     * Opens a terminal on the given console handles and prepares the console for VT output.
     *
     * <p>In order: the arguments are checked for {@code null}; both handles are checked for
     * {@code NULL} and {@code INVALID_HANDLE_VALUE}; both are checked to be consoles with
     * {@code GetConsoleMode}, input first. Up to here nothing has changed. Then, unless already in
     * effect, the output mode gets VT processing (verified by reading it back) and the output code
     * page becomes UTF-8. If any of these steps fails, what was changed before is put back and a
     * failure of that restore is attached as suppressed. Finally the environment is read once,
     * through {@link TerminalCapabilities#fromEnvironment(Map)}, and not kept.</p>
     *
     * @param kernel32     the linked bindings; must not be {@code null}
     * @param inputHandle  the console input handle; must not be {@code null}
     * @param outputHandle the console output handle; must not be {@code null}
     * @param environment  the environment the capabilities are derived from; must not be
     *                     {@code null}
     * @return the open terminal
     * @throws NullPointerException   if any argument is {@code null}; the message is the parameter
     *                                name
     * @throws IOException            if a handle is missing or not a console, if the console does
     *                                not accept virtual terminal output, or if reading or setting
     *                                the output code page fails; the console output mode and code
     *                                page are then as they were before the call
     * @throws IllegalCallerException if native access is denied
     */
    @Contract("_, _, _, _ -> new")
    @NotNull
    static WindowsTerminalProvider open(@NotNull final Kernel32 kernel32,
                                        @NotNull final MemorySegment inputHandle,
                                        @NotNull final MemorySegment outputHandle,
                                        @NotNull final Map<String, String> environment)
            throws IOException {
        Objects.requireNonNull(kernel32, "kernel32");
        Objects.requireNonNull(inputHandle, "inputHandle");
        Objects.requireNonNull(outputHandle, "outputHandle");
        Objects.requireNonNull(environment, "environment");
        if (WindowsConsole.isMissingHandle(inputHandle)) {
            throw new IOException("standard input has no console handle");
        }
        if (WindowsConsole.isMissingHandle(outputHandle)) {
            throw new IOException("standard output has no console handle");
        }

        final int outputMode;
        boolean outputModeChanged = false;
        final int codePage;
        boolean codePageChanged = false;
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = kernel32.allocateCallState(arena);
            final MemorySegment mode = arena.allocate(JAVA_INT);
            if (kernel32.getConsoleMode(state, inputHandle, mode) == 0) {
                throw new IOException("standard input is not a console (GetConsoleMode, GetLastError "
                        + kernel32.lastError(state) + ")");
            }
            if (kernel32.getConsoleMode(state, outputHandle, mode) == 0) {
                throw new IOException("standard output is not a console (GetConsoleMode, GetLastError "
                        + kernel32.lastError(state) + ")");
            }
            outputMode = mode.get(JAVA_INT, 0);

            if (!WindowsConsole.isVtOutput(outputMode)) {
                if (kernel32.setConsoleMode(state, outputHandle, WindowsConsole.vtOutputMode(outputMode)) == 0) {
                    final IOException failure = new IOException(
                            "the console does not support virtual terminal output (SetConsoleMode, GetLastError "
                                    + kernel32.lastError(state) + ")");
                    restoreSuppressing(kernel32, outputHandle, "output", outputMode, failure);
                    throw failure;
                }
                final IOException verifyFailure;
                if (kernel32.getConsoleMode(state, outputHandle, mode) == 0) {
                    verifyFailure = Kernel32.failure("GetConsoleMode", "output", kernel32.lastError(state));
                } else if (!WindowsConsole.isVtOutput(mode.get(JAVA_INT, 0))) {
                    verifyFailure = new IOException("the console did not accept virtual terminal output mode");
                } else {
                    verifyFailure = null;
                }
                if (verifyFailure != null) {
                    restoreSuppressing(kernel32, outputHandle, "output", outputMode, verifyFailure);
                    throw verifyFailure;
                }
                outputModeChanged = true;
            }

            codePage = kernel32.getConsoleOutputCp(state);
            if (codePage == 0) {
                final IOException failure =
                        Kernel32.failure("GetConsoleOutputCP", "output", kernel32.lastError(state));
                if (outputModeChanged) {
                    restoreSuppressing(kernel32, outputHandle, "output", outputMode, failure);
                }
                throw failure;
            }
            if (codePage != WindowsConsole.CP_UTF8) {
                if (kernel32.setConsoleOutputCp(state, WindowsConsole.CP_UTF8) == 0) {
                    final IOException failure =
                            Kernel32.failure("SetConsoleOutputCP", "output", kernel32.lastError(state));
                    if (outputModeChanged) {
                        restoreSuppressing(kernel32, outputHandle, "output", outputMode, failure);
                    }
                    throw failure;
                }
                codePageChanged = true;
            }
        }

        final TerminalCapabilities capabilities = TerminalCapabilities.fromEnvironment(environment);
        return new WindowsTerminalProvider(kernel32, inputHandle, outputHandle, capabilities,
                outputMode, outputModeChanged, codePage, codePageChanged);
    }

    /**
     * Writes a captured console mode back after a failed switch.
     *
     * <p>A restore failure must not hide the failure that caused it, so it is attached to
     * {@code primary} as suppressed instead of being thrown. Static so that {@link #open} can use
     * it before an instance exists.</p>
     *
     * @param kernel32   the bindings; must not be {@code null}
     * @param handle     the console handle whose mode is restored; must not be {@code null}
     * @param handleName {@code "input"} or {@code "output"}, for the failure message; must not be
     *                   {@code null}
     * @param mode       the captured mode to write back
     * @param primary    the failure that made the restore necessary, which receives a restore
     *                   failure as suppressed; must not be {@code null}
     */
    private static void restoreSuppressing(@NotNull final Kernel32 kernel32, @NotNull final MemorySegment handle,
                                           @NotNull final String handleName, final int mode,
                                           @NotNull final Exception primary) {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = kernel32.allocateCallState(arena);
            if (kernel32.setConsoleMode(state, handle, mode) == 0) {
                primary.addSuppressed(Kernel32.failure("SetConsoleMode", handleName, kernel32.lastError(state)));
            }
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Queries {@code GetConsoleScreenBufferInfo} on the output handle on every call and reports
     * the visible window, not the screen buffer with its scrollback. The closed check reads the
     * volatile flag without taking the lock, so a size query never waits for a raw-mode change on
     * another thread.</p>
     *
     * @return a new size of the visible console window; never {@code null}
     * @throws IllegalStateException if this terminal is closed
     * @throws IOException           if {@code GetConsoleScreenBufferInfo} fails; the message names
     *                               the call, the handle and the last error
     */
    @Override
    @NotNull
    public TerminalSize size() throws IOException {
        if (this.closed) {
            throw new IllegalStateException("terminal is closed");
        }
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = this.kernel32.allocateCallState(arena);
            final MemorySegment info = arena.allocate(WindowsConsole.CONSOLE_SCREEN_BUFFER_INFO);
            if (this.kernel32.getConsoleScreenBufferInfo(state, this.outputHandle, info) == 0) {
                throw Kernel32.failure("GetConsoleScreenBufferInfo", "output", this.kernel32.lastError(state));
            }
            return WindowsConsole.windowSize(info);
        }
    }

    /**
     * {@inheritDoc}
     *
     * @return the snapshot taken when opening; the same instance on every call, also after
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
     * <p>Under {@code lock}: reads the input and output modes, writes the raw input mode and then
     * the raw output mode with {@code SetConsoleMode}, and reads both back to verify. If writing or
     * verifying fails, the captured modes are written back - the input mode even when only its own
     * write failed, because the console may have stored it anyway - and restore failures are
     * attached as suppressed. The returned handle has its shutdown hook registered; if the JVM is
     * already shutting down, the handle is closed again and the {@link IllegalStateException} from
     * the registration is rethrown, with a restore failure attached as suppressed.</p>
     *
     * @return a new {@link WindowsRawModeHandle} holding the captured modes
     * @throws IllegalStateException if this terminal is closed, if a handle obtained from it is still
     *                               open, or if the JVM is already shutting down
     * @throws IOException           if {@code GetConsoleMode} or {@code SetConsoleMode} fails, or if
     *                               the read-back modes are not raw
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

            final int inputMode;
            final int outputMode;
            try (Arena arena = Arena.ofConfined()) {
                final MemorySegment state = this.kernel32.allocateCallState(arena);
                final MemorySegment mode = arena.allocate(JAVA_INT);
                if (this.kernel32.getConsoleMode(state, this.inputHandle, mode) == 0) {
                    throw Kernel32.failure("GetConsoleMode", "input", this.kernel32.lastError(state));
                }
                inputMode = mode.get(JAVA_INT, 0);
                if (this.kernel32.getConsoleMode(state, this.outputHandle, mode) == 0) {
                    throw Kernel32.failure("GetConsoleMode", "output", this.kernel32.lastError(state));
                }
                outputMode = mode.get(JAVA_INT, 0);

                if (this.kernel32.setConsoleMode(state, this.inputHandle,
                        WindowsConsole.rawInputMode(inputMode)) == 0) {
                    final IOException failure = Kernel32.failure("SetConsoleMode", "input",
                            this.kernel32.lastError(state));
                    restoreSuppressing(this.kernel32, this.inputHandle, "input", inputMode, failure);
                    throw failure;
                }
                if (this.kernel32.setConsoleMode(state, this.outputHandle,
                        WindowsConsole.rawOutputMode(outputMode)) == 0) {
                    final IOException failure =
                            Kernel32.failure("SetConsoleMode", "output", this.kernel32.lastError(state));
                    restoreBothSuppressing(inputMode, outputMode, failure);
                    throw failure;
                }

                final IOException verifyFailure;
                if (this.kernel32.getConsoleMode(state, this.inputHandle, mode) == 0) {
                    verifyFailure = Kernel32.failure("GetConsoleMode", "input", this.kernel32.lastError(state));
                } else if (!WindowsConsole.isRawInput(mode.get(JAVA_INT, 0))) {
                    verifyFailure = new IOException("the console did not accept raw mode on the input handle");
                } else if (this.kernel32.getConsoleMode(state, this.outputHandle, mode) == 0) {
                    verifyFailure = Kernel32.failure("GetConsoleMode", "output", this.kernel32.lastError(state));
                } else if (!WindowsConsole.isRawOutput(mode.get(JAVA_INT, 0))) {
                    verifyFailure = new IOException("the console did not accept raw mode on the output handle");
                } else {
                    verifyFailure = null;
                }
                if (verifyFailure != null) {
                    restoreBothSuppressing(inputMode, outputMode, verifyFailure);
                    throw verifyFailure;
                }
            }

            final WindowsRawModeHandle handle = new WindowsRawModeHandle(this.lock, this.kernel32, this.inputHandle,
                    this.outputHandle,
                    inputMode, outputMode, this);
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
     * Writes both captured modes back after a failed raw-mode switch, input first.
     *
     * @param inputMode  the captured input mode
     * @param outputMode the captured output mode
     * @param primary    the failure that made the restore necessary, which receives restore
     *                   failures as suppressed; must not be {@code null}
     */
    private void restoreBothSuppressing(final int inputMode, final int outputMode, @NotNull final Exception primary) {
        restoreSuppressing(this.kernel32, this.inputHandle, "input", inputMode, primary);
        restoreSuppressing(this.kernel32, this.outputHandle, "output", outputMode, primary);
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
    void rawModeEnded(@NotNull final WindowsRawModeHandle handle) {
        synchronized (this.lock) {
            if (this.active == handle) {
                this.active = null;
            }
        }
    }

    /**
     * {@inheritDoc}
     *
     * @return the {@link WindowsRawByteChannel} created with this terminal; the same instance on
     *         every call, also after {@link #close()}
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
     * <p>Under {@code lock}, the first call runs the action of the active raw-mode handle, if one
     * is set, while the channel is still open; if the action itself closes the terminal, that
     * inner call does the work. It then sets the closed flag and marks the channel closed, then
     * undoes the console changes in reverse order of acquisition: the active raw-mode handle, if
     * any, is closed; the output code page is written back if opening changed it; the output mode
     * captured when opening is written back if opening changed it, even if the application changed
     * output settings in between. Every step is attempted even if an earlier one failed. The console
     * handles are never closed.</p>
     *
     * @throws UncheckedIOException if a restore fails; its cause is the first failure, later
     *                              failures are attached to it as suppressed; the terminal is
     *                              closed regardless
     * @throws RuntimeException     if the action of the active handle throws it; a restore
     *                              failure is attached as suppressed
     */
    @Override
    public void close() {
        synchronized (this.lock) {
            if (this.closed) {
                return;
            }
            final Runnable action = this.active == null ? null : this.active.takeTerminalCloseAction();
            final Throwable actionFailure = action == null ? null : CloseActions.run(action);
            if (this.closed) {
                CloseActions.rethrow(actionFailure);
                return;
            }
            try {
                closeConsole();
            } catch (UncheckedIOException restoreFailure) {
                if (actionFailure == null) {
                    throw restoreFailure;
                }
                actionFailure.addSuppressed(restoreFailure);
            }
            CloseActions.rethrow(actionFailure);
        }
    }

    /**
     * Closes the channel and undoes the console changes on behalf of {@link #close()}, which
     * holds {@code lock} and has run the action of the active handle.
     *
     * @throws UncheckedIOException if a restore fails; its cause is the first failure, later
     *                              failures are attached to it as suppressed
     */
    private void closeConsole() {
        this.closed = true;
        this.channel.markClosed();

        IOException failure = null;
        if (this.active != null) {
            try {
                this.active.close();
            } catch (UncheckedIOException restoreFailure) {
                failure = restoreFailure.getCause();
            }
        }
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = this.kernel32.allocateCallState(arena);
            if (this.codePageChanged && this.kernel32.setConsoleOutputCp(state, this.originalCodePage) == 0) {
                failure = firstOf(failure,
                        Kernel32.failure("SetConsoleOutputCP", "output", this.kernel32.lastError(state)));
            }
            if (this.outputModeChanged && this.kernel32.setConsoleMode(state, this.outputHandle,
                    this.originalOutputMode) == 0) {
                failure = firstOf(failure,
                        Kernel32.failure("SetConsoleMode", "output", this.kernel32.lastError(state)));
            }
        }
        if (failure != null) {
            throw new UncheckedIOException(failure);
        }
    }

    /**
     * Combines failures so that the first one is reported and later ones are kept as suppressed.
     *
     * @param first the failure collected so far, or {@code null} if none
     * @param next  the failure that just happened; must not be {@code null}
     * @return {@code first} with {@code next} attached as suppressed, or {@code next} if
     *         {@code first} is {@code null}
     */
    @Contract("null, _ -> param2; !null, _ -> param1")
    @NotNull
    private static IOException firstOf(@Nullable final IOException first, @NotNull final IOException next) {
        if (first == null) {
            return next;
        }
        first.addSuppressed(next);
        return first;
    }
}
