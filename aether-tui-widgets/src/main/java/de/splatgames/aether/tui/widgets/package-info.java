/**
 * Ready-made components for views.
 *
 * <p>The widgets build on the view layer. They are ordinary mutable objects that a view keeps in its
 * fields, hands input to - usually through a {@link de.splatgames.aether.tui.view.FocusRing} - and
 * draws every frame. They never write to the terminal, block or start threads; what they cause is
 * returned as a {@link de.splatgames.aether.tui.core.Cmd} inside a
 * {@link de.splatgames.aether.tui.view.DispatchResult}, like everything else in a view.</p>
 *
 * <h2>Types</h2>
 * <ul>
 *   <li>{@link de.splatgames.aether.tui.widgets.TextInput} - a single-line text field with editing
 *       by user-perceived character, readline-style shortcuts, bracketed paste, horizontal scrolling
 *       and a placeholder;</li>
 *   <li>{@link de.splatgames.aether.tui.widgets.ListWidget} - a vertical list with a single selection
 *       by keyboard, click and wheel, a scrolling window that follows the selection, and selection and
 *       submit listeners;</li>
 *   <li>{@link de.splatgames.aether.tui.widgets.TabBar} - a one-row strip of tabs switched by keyboard
 *       and click, with a highlight for the tab under the pointer and hover tracker support;</li>
 *   <li>{@link de.splatgames.aether.tui.widgets.Table} - a header and rows in columns of fixed or
 *       proportional width, with a single row selection and a scrolling window;</li>
 *   <li>{@link de.splatgames.aether.tui.widgets.Spinner} - an animated activity indicator with
 *       built-in frame sets, start, stop, suspend and resume, and smooth style transitions.</li>
 * </ul>
 *
 * <h2>How Widgets Behave</h2>
 * <ul>
 *   <li><b>Focus</b> - a widget that takes keyboard input implements
 *       {@link de.splatgames.aether.tui.view.Focusable}. It tracks its focus from
 *       {@code onFocusGained} and {@code onFocusLost} and reports it through {@code isFocused()}. A
 *       view that uses a widget without a focus ring calls {@code onFocusGained()} itself.</li>
 *   <li><b>Rendering</b> - {@code render(ScreenBuffer, Region, Theme)} draws the widget into a
 *       {@link de.splatgames.aether.tui.view.Region} of the buffer: it fills the whole region with
 *       the theme's base style, draws nothing outside the region even where the buffer would allow
 *       it, draws nothing at all for an empty region, and places the terminal cursor only while
 *       focused and only inside the buffer. It never hides a cursor that something else placed, and
 *       it never changes content or calls a listener.</li>
 *   <li><b>Events</b> - a widget reports what happened through listeners registered with fluent
 *       {@code onXxx} methods, one listener per event; registering again replaces it. A listener is
 *       called synchronously from inside the input handler, after the state change, and returns the
 *       {@link de.splatgames.aether.tui.core.Cmd} that becomes the handler's result. Setters called
 *       from code never call a listener.</li>
 *   <li><b>Mouse</b> - a focus ring does not route mouse events, so a view passes each
 *       {@link de.splatgames.aether.tui.input.MouseEvent} to the {@code handleMouse} method of a widget
 *       that takes mouse input. The widget works on the layout of its last render: before its first
 *       render every event is ignored, and outside that layout an event is ignored unless it ends a
 *       hover highlight. The view's {@code mouseMode()} decides which mouse events arrive at all.</li>
 *   <li><b>Keys</b> - a key the widget recognizes is consumed even if it changes nothing; any other
 *       key, and always Tab and Shift+Tab, is ignored, so focus traversal and the view's own key
 *       bindings keep working.</li>
 *   <li><b>Animation</b> - an animated widget schedules its own tick messages with
 *       {@link de.splatgames.aether.tui.core.Cmd#every Cmd.every} and starts no thread. The view
 *       forwards messages to the widget's {@code handle} and returns the commands of {@code start},
 *       {@code resume} and {@code handle}; it calls {@code suspend()} when the view is covered. Ticks
 *       of a stopped or suspended widget are swallowed without scheduling more.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>No widget is thread-safe. A widget is confined to the thread that runs its view - in an
 * application the event loop thread. Other threads post a message to the event loop instead of
 * calling a widget.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * final class LoginView implements View {
 *     private final TextInput user = new TextInput();
 *     private final TextInput host = new TextInput();
 *     private final FocusRing focus = new FocusRing();
 *     private String status = "";
 *
 *     LoginView() {
 *         user.setPlaceholder("user name");
 *         host.setPlaceholder("host, then Enter");
 *         host.onSubmit(text -> {
 *             status = "connecting to " + user.text() + "@" + text;
 *             return Cmd.none();
 *         });
 *     }
 *
 *     @Override
 *     public Cmd onEnter(ViewContext context) {
 *         return focus.isEmpty() ? Cmd.batch(focus.add(user), focus.add(host)) : Cmd.none();
 *     }
 *
 *     @Override
 *     public DispatchResult handle(Msg msg) {
 *         if (msg instanceof Msg.Input(InputEvent event)) {
 *             return focus.dispatch(event);             // Tab moves from user to host
 *         }
 *         return DispatchResult.ignored();
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         Theme theme = AetherContext.current().theme();
 *         screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", theme.baseStyle()));
 *         int fieldWidth = Math.max(0, screen.width() - 8);
 *         if (screen.height() >= 3) {
 *             screen.putString(0, 0, "User:", theme.baseStyle());
 *             user.render(screen, new Region(8, 0, fieldWidth, 1), theme);
 *             screen.putString(0, 1, "Host:", theme.baseStyle());
 *             host.render(screen, new Region(8, 1, fieldWidth, 1), theme);
 *             screen.putString(0, 2, status, theme.baseStyle().withDim(true));
 *         }
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
package de.splatgames.aether.tui.widgets;
