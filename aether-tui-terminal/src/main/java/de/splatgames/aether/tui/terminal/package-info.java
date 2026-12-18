/**
 * Low-level terminal access for Aether TUI: terminal detection, raw input mode, terminal size
 * and timeout-bounded byte input and output.
 *
 * <p>{@code aether-tui-terminal} is the only Aether TUI artifact that uses
 * {@code java.lang.foreign}. Everything above it is platform-neutral Java that talks to the
 * terminal through the interfaces in this package. The native bindings live in {@code internal}
 * packages, which are not part of the public API.</p>
 *
 * <h2>Native Access</h2>
 * <p>This package calls restricted methods of {@link java.lang.foreign.Linker}. Grant native
 * access when launching the application with {@code --enable-native-access=ALL-UNNAMED}, or with
 * the manifest attribute {@code Enable-Native-Access: ALL-UNNAMED} in an executable JAR.</p>
 * <p>Without the flag the JVM prints a warning on first use; a JVM started with
 * {@code --illegal-native-access=deny} rejects the call with an {@link IllegalCallerException}.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (Terminal terminal = Terminal.open();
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
package de.splatgames.aether.tui.terminal;
