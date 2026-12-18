/**
 * The view layer of Aether TUI: a stack of views run by the event loop, view-local focus, mouse
 * hover and click tracking, alignment, and keyboard shortcuts.
 *
 * <p>An application builds its screens as {@link de.splatgames.aether.tui.view.View}s and runs a
 * {@link de.splatgames.aether.tui.view.ViewStack}, which is the
 * {@link de.splatgames.aether.tui.core.Program} the {@link de.splatgames.aether.tui.core.EventLoop}
 * executes. Everything in this package plugs into that single loop: view code never blocks,
 * starts threads or writes to the terminal, but returns {@link de.splatgames.aether.tui.core.Cmd}s
 * that the loop executes.</p>
 *
 * <h2>Types</h2>
 * <ul>
 *   <li>{@link de.splatgames.aether.tui.view.View} - a screen or overlay with lifecycle callbacks,
 *       a message handler, rendering, and the declared properties modal, opaque and mouse
 *       mode;</li>
 *   <li>{@link de.splatgames.aether.tui.view.ViewStack} - push, pop, replace and remove, message
 *       routing, layered rendering and the mouse mode of the views receiving input;</li>
 *   <li>{@link de.splatgames.aether.tui.view.ViewContext} - the handle a view receives for one stay
 *       on the stack;</li>
 *   <li>{@link de.splatgames.aether.tui.view.DispatchResult} - the answer of every handler:
 *       consumed with a command, or ignored;</li>
 *   <li>{@link de.splatgames.aether.tui.view.TeaView},
 *       {@link de.splatgames.aether.tui.view.TeaViewHost} - the Elm Architecture for a view: an
 *       immutable model, messages, a pure update, and the host that runs it on the stack;</li>
 *   <li>{@link de.splatgames.aether.tui.view.Focusable},
 *       {@link de.splatgames.aether.tui.view.FocusRing} - ordered focus inside a view with Tab and
 *       Shift+Tab traversal;</li>
 *   <li>{@link de.splatgames.aether.tui.view.Hoverable},
 *       {@link de.splatgames.aether.tui.view.HoverTracker} - hit testing, hover enter and exit, and
 *       clicks;</li>
 *   <li>{@link de.splatgames.aether.tui.view.Align}, {@link de.splatgames.aether.tui.view.Layout},
 *       {@link de.splatgames.aether.tui.view.Region} - alignment and centering arithmetic;</li>
 *   <li>{@link de.splatgames.aether.tui.view.KeyBinding},
 *       {@link de.splatgames.aether.tui.view.Keymap} - declarative shortcuts of a view.</li>
 * </ul>
 *
 * <h2>Input Routing</h2>
 * <p>Input is routed in two stages. The stack decides which view receives it: key, paste and
 * mouse input goes to the top view and, past non-modal views, to the views below, stopping at the
 * first modal view. The view decides which component receives it: it checks its
 * {@link de.splatgames.aether.tui.view.Keymap} first, then hands the input to its
 * {@link de.splatgames.aether.tui.view.FocusRing}, which passes it to the focused component.
 * Resize events reach every view; other messages are offered to every view from the top down
 * until one consumes them.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>No type in this package is thread-safe apart from the immutable values
 * ({@link de.splatgames.aether.tui.view.Region}, {@link de.splatgames.aether.tui.view.Align},
 * {@link de.splatgames.aether.tui.view.DispatchResult} and bindings of immutable actions). Views
 * and their stacks, rings, trackers and keymaps are confined to one thread at a time - in an
 * application the event loop thread. Other threads post a message to the event loop.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * final class Home implements View {
 *     private final FocusRing focus = new FocusRing();
 *     private final Keymap<Supplier<Cmd>> keymap = new Keymap<>();
 *     private final NameField name = new NameField();      // implements Focusable
 *     private final NameField email = new NameField();
 *
 *     @Override
 *     public Cmd onEnter(ViewContext context) {
 *         keymap.bind(new KeyEvent.CharKey('o', Modifiers.CONTROL), "open dialog", () -> {
 *             context.stack().push(new ConfirmDialog());       // modal, drawn over Home
 *             return Cmd.none();
 *         });
 *         keymap.bind(new KeyEvent.CharKey('c', Modifiers.CONTROL), "quit", Cmd::quit);
 *         return Cmd.batch(focus.add(name), focus.add(email));
 *     }
 *
 *     @Override
 *     public DispatchResult handle(Msg msg) {
 *         if (msg instanceof Msg.Input(KeyEvent key)) {
 *             DispatchResult shortcut = Keymap.dispatch(keymap, key);
 *             if (shortcut.isConsumed()) {
 *                 return shortcut;
 *             }
 *         }
 *         if (msg instanceof Msg.Input(InputEvent event)) {
 *             return focus.dispatch(event);
 *         }
 *         return DispatchResult.ignored();
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         Style style = AetherContext.current().theme().baseStyle();
 *         name.render(screen, 1, style, focus.focused().orElse(null) == name);
 *         email.render(screen, 2, style, focus.focused().orElse(null) == email);
 *     }
 * }
 *
 * ViewStack stack = new ViewStack();
 * stack.push(new Home());
 * try (Terminal terminal = Terminal.open();
 *      EventLoop loop = EventLoop.builder(terminal).build()) {
 *     loop.run(stack);
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
package de.splatgames.aether.tui.view;
