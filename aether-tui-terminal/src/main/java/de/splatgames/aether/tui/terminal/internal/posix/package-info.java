/**
 * The POSIX terminal backend: {@code java.lang.foreign} bindings to the C library and the
 * {@link de.splatgames.aether.tui.terminal.Terminal} implementation built on them.
 *
 * <p>This package is internal to Aether TUI and not part of its public API; applications reach it
 * only through {@link de.splatgames.aether.tui.terminal.Terminal#open()}. Every type carries
 * {@link org.jetbrains.annotations.ApiStatus.Internal}.</p>
 *
 * <h2>Structure</h2>
 * <ul>
 *   <li>{@link de.splatgames.aether.tui.terminal.internal.posix.PosixAbi} - the platform facts a C
 *       library differs in: struct layouts, flag bits, request and error numbers; implemented
 *       once per C library:
 *       {@link de.splatgames.aether.tui.terminal.internal.posix.LinuxTermios} for glibc on Linux
 *       x86_64 and aarch64,
 *       {@link de.splatgames.aether.tui.terminal.internal.posix.DarwinTermios} for macOS on arm64
 *       and x86_64;</li>
 *   <li>{@link de.splatgames.aether.tui.terminal.internal.posix.LibC} - the downcall handles for
 *       {@code isatty}, {@code tcgetattr}, {@code tcsetattr}, {@code ioctl}, {@code poll},
 *       {@code read} and {@code write}, each capturing {@code errno};</li>
 *   <li>{@link de.splatgames.aether.tui.terminal.internal.posix.PosixTerminalProvider} - the
 *       terminal on a pair of file descriptors;</li>
 *   <li>{@link de.splatgames.aether.tui.terminal.internal.posix.PosixRawModeHandle} - the restore
 *       path of raw mode, including the shutdown hook;</li>
 *   <li>{@link de.splatgames.aether.tui.terminal.internal.posix.PosixRawByteChannel} - byte input
 *       bounded by {@code poll} timeouts and complete byte output.</li>
 * </ul>
 *
 * <h2>Native Access</h2>
 * <p>Linking the bindings is a restricted operation. Grant it with
 * {@code --enable-native-access=ALL-UNNAMED}, or with the manifest attribute
 * {@code Enable-Native-Access: ALL-UNNAMED} in an executable JAR.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (PosixTerminalProvider terminal =
 *              PosixTerminalProvider.open(LinuxTermios.INSTANCE, 0, 1, System.getenv());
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
package de.splatgames.aether.tui.terminal.internal.posix;
