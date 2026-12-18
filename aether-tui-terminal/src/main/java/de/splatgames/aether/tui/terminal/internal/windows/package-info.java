/**
 * The Windows console backend: {@code java.lang.foreign} bindings to {@code kernel32.dll} and the
 * {@link de.splatgames.aether.tui.terminal.Terminal} implementation built on them.
 *
 * <p>This package is internal to Aether TUI and not part of its public API; applications reach it
 * only through {@link de.splatgames.aether.tui.terminal.Terminal#open()}, which selects it on
 * Windows 10 and 11 on x86_64. Every type carries
 * {@link org.jetbrains.annotations.ApiStatus.Internal}.</p>
 *
 * <p>The backend drives the console with VT sequences like every other platform. Opening a
 * terminal enables virtual terminal processing and the UTF-8 output code page; raw mode switches
 * the console input to VT input without line editing, echo or Ctrl+C processing. Input is read as
 * UTF-16 key records and delivered as UTF-8 bytes; a window resize is seen by polling the
 * terminal size.</p>
 *
 * <h2>Structure</h2>
 * <ul>
 *   <li>{@link de.splatgames.aether.tui.terminal.internal.windows.WindowsConsole} - constants,
 *       struct layouts and the pure mode, size and timeout arithmetic;</li>
 *   <li>{@link de.splatgames.aether.tui.terminal.internal.windows.KeyRecordTranscoder} - turns
 *       {@code INPUT_RECORD}s into UTF-8 bytes;</li>
 *   <li>{@link de.splatgames.aether.tui.terminal.internal.windows.Kernel32} - the downcall handles
 *       for the console functions, each capturing {@code GetLastError};</li>
 *   <li>{@link de.splatgames.aether.tui.terminal.internal.windows.WindowsTerminalProvider} - the
 *       terminal on a pair of console handles;</li>
 *   <li>{@link de.splatgames.aether.tui.terminal.internal.windows.WindowsRawModeHandle} - the
 *       restore path of raw mode, including the shutdown hook;</li>
 *   <li>{@link de.splatgames.aether.tui.terminal.internal.windows.WindowsRawByteChannel} - byte
 *       input bounded by wait timeouts and complete byte output.</li>
 * </ul>
 *
 * <h2>Native Access</h2>
 * <p>Linking the bindings is a restricted operation. Grant it with
 * {@code --enable-native-access=ALL-UNNAMED}, or with the manifest attribute
 * {@code Enable-Native-Access: ALL-UNNAMED} in an executable JAR.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (WindowsTerminalProvider terminal = WindowsTerminalProvider.openStandardHandles(System.getenv());
 *      RawModeHandle raw = terminal.enterRawMode()) {
 *     byte[] buffer = new byte[64];
 *     int n = terminal.channel().read(buffer, 0, buffer.length, Duration.ofMillis(100));
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see de.splatgames.aether.tui.terminal.Terminal
 * @since 0.1.0
 */
@ApiStatus.Internal
package de.splatgames.aether.tui.terminal.internal.windows;

import org.jetbrains.annotations.ApiStatus;
