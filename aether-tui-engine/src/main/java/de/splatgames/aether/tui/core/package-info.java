/**
 * The runtime of Aether TUI: the event loop that runs an application on a terminal
 * ({@link de.splatgames.aether.tui.core.EventLoop}), the application contract
 * ({@link de.splatgames.aether.tui.core.Program}), messages ({@link de.splatgames.aether.tui.core.Msg}),
 * declarative side effects ({@link de.splatgames.aether.tui.core.Cmd},
 * {@link de.splatgames.aether.tui.core.MouseMode}) and the scoped application context
 * ({@link de.splatgames.aether.tui.core.AetherContext}).
 *
 * <p>This package builds on the public interfaces of {@code aether-tui-terminal}:
 * {@link de.splatgames.aether.tui.core.EventLoop#builder} takes a
 * {@link de.splatgames.aether.tui.terminal.Terminal}.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * Program hello = new Program() {
 *     @Override
 *     public Cmd update(Msg msg) {
 *         return msg instanceof Msg.Input(KeyEvent key) ? Cmd.quit() : Cmd.none();
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         screen.putString(0, 0, "Hello - press any key", AetherContext.current().theme().baseStyle());
 *     }
 * };
 *
 * try (Terminal terminal = Terminal.open();
 *      EventLoop loop = EventLoop.builder(terminal).build()) {
 *     loop.run(hello);
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
package de.splatgames.aether.tui.core;
