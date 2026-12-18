package de.splatgames.aether.tui.examples;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Position;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.TextWidth;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.Align;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Focusable;
import de.splatgames.aether.tui.view.HoverTracker;
import de.splatgames.aether.tui.view.Hoverable;
import de.splatgames.aether.tui.view.KeyBinding;
import de.splatgames.aether.tui.view.Keymap;
import de.splatgames.aether.tui.view.Layout;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.view.ViewStack;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A small application built from views on a {@link ViewStack}: a form with focus traversal, a
 * modal dialog with hoverable buttons, and toasts that close themselves.
 *
 * <p>The demo shows each part of the view layer once:</p>
 * <ul>
 *   <li>the <b>home view</b> at the bottom of the stack holds three text fields in a
 *       {@link FocusRing}: typing edits the focused field, Backspace deletes, pasted text is
 *       appended, Tab and Shift+Tab move the focus; the focused field is highlighted and shows the
 *       cursor;</li>
 *   <li>its {@link Keymap} binds Ctrl+O (open the dialog), Ctrl+T (show a toast) and Ctrl+C
 *       (quit); the help line is generated from {@link Keymap#bindings()};</li>
 *   <li>the <b>dialog</b> is modal and not opaque, so the form stays visible behind it but
 *       receives no input; it asks for {@link MouseMode#ALL_MOTION}, and its two buttons, tracked
 *       by a {@link HoverTracker}, highlight under the pointer and flash for 150 milliseconds when
 *       clicked before the dialog closes; Esc closes it too;</li>
 *   <li>a <b>toast</b> is neither modal nor opaque: it is drawn in the bottom-right corner with
 *       {@link Layout#draw}, lets keys through to the form and closes itself after two seconds
 *       with a {@link Cmd#tick} message;</li>
 *   <li>when the home view closes the application ends, because an empty stack quits.</li>
 * </ul>
 *
 * <h2>Running</h2>
 * <p>Build with {@code mvn -B clean verify}, then run from the repository root in a real
 * terminal:</p>
 * <pre>{@code
 * CP=aether-tui-terminal/target/classes:aether-tui-engine/target/classes
 * CP=$CP:aether-tui-api/target/classes:aether-tui-examples/target/classes
 * java --enable-native-access=ALL-UNNAMED -cp "$CP" de.splatgames.aether.tui.examples.ViewStackDemo
 * }</pre>
 *
 * @author Erik Pförtner
 * @see ViewStack
 * @see View
 * @see FocusRing
 * @see HoverTracker
 * @see Keymap
 * @since 0.1.0
 */
public final class ViewStackDemo {

    /**
     * How long a clicked button stays highlighted before the dialog closes.
     */
    @NotNull
    private static final Duration FLASH = Duration.ofMillis(150);

    /**
     * How long a toast stays on screen.
     */
    @NotNull
    private static final Duration TOAST_TIME = Duration.ofSeconds(2);

    /**
     * Prevents instantiation; the demo is only reachable through {@link #main(String[])}.
     */
    private ViewStackDemo() {
    }

    /**
     * Runs the demo until Ctrl+C or end of input.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ViewStackDemo.main(new String[0]);
     * }</pre>
     *
     * @param args ignored
     * @throws IOException if standard input or output is not a terminal, or terminal I/O fails
     */
    @Blocking
    public static void main(@NotNull final String[] args) throws IOException {
        final ViewStack stack = new ViewStack();
        stack.push(new Home());
        try (Terminal terminal = Terminal.open();
             EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(stack);
        }
    }

    /**
     * Returns a short human-readable name of a key, for the help line.
     *
     * <p>Only the kinds of keys the demo binds are named specially; anything else falls back to the
     * event's own text.</p>
     *
     * @param key the key; must not be {@code null}
     * @return the name, for example {@code "Ctrl+O"}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static String keyName(@NotNull final KeyEvent key) {
        if (key instanceof KeyEvent.CharKey(int codePoint, Modifiers modifiers) && modifiers.control()) {
            return "Ctrl+" + Character.toString(Character.toUpperCase(codePoint));
        }
        return key.toString();
    }

    /**
     * The message a toast schedules to close itself.
     *
     * @param toast the toast that scheduled it; never {@code null}
     */
    private record HideToast(@NotNull Toast toast) implements Msg {
    }

    /**
     * The message a button's click flash schedules, delivered when the flash is over.
     *
     * @param button the button that was clicked; never {@code null}
     */
    private record FlashEnded(@NotNull Button button) implements Msg {
    }

    /**
     * A one-line text field that can hold the focus.
     *
     * <p>Mutated only by its {@link FocusRing} on the event loop thread.</p>
     */
    private static final class TextField implements Focusable {

        /**
         * The label drawn in front of the field.
         */
        @NotNull
        private final String label;

        /**
         * The text typed so far.
         */
        @NotNull
        private final StringBuilder text = new StringBuilder();

        /**
         * Creates an empty field.
         *
         * @param label the label drawn in front of the field; must not be {@code null}
         */
        private TextField(@NotNull final String label) {
            this.label = label;
        }

        /**
         * Appends printable characters typed without modifiers and deletes with Backspace.
         *
         * <p>Every other key - Tab included - is ignored, so the ring can use Tab for traversal and
         * the view's shortcuts are not swallowed.</p>
         *
         * @param key the key; never {@code null}
         * @return consumed for typing and Backspace, ignored otherwise; never {@code null}
         */
        @Override
        @NotNull
        public DispatchResult handleKey(@NotNull final KeyEvent key) {
            return switch (key) {
                case KeyEvent.CharKey(int codePoint, Modifiers modifiers) when modifiers.isNone() -> {
                    this.text.appendCodePoint(codePoint);
                    yield DispatchResult.consumed();
                }
                case KeyEvent.SpecialKey(KeyEvent.SpecialKeyType type, Modifiers modifiers)
                        when type == KeyEvent.SpecialKeyType.BACKSPACE && modifiers.isNone() -> {
                    if (!this.text.isEmpty()) {
                        this.text.setLength(this.text.offsetByCodePoints(this.text.length(), -1));
                    }
                    yield DispatchResult.consumed();
                }
                case KeyEvent.CharKey ignoredCharKey -> DispatchResult.ignored();
                case KeyEvent.SpecialKey ignoredSpecialKey -> DispatchResult.ignored();
                case KeyEvent.FunctionKey ignoredFunctionKey -> DispatchResult.ignored();
            };
        }

        /**
         * Appends pasted text, with line breaks and tabs turned into spaces.
         *
         * @param paste the paste; never {@code null}
         * @return consumed; never {@code null}
         */
        @Override
        @NotNull
        public DispatchResult handlePaste(@NotNull final PasteEvent paste) {
            this.text.append(paste.text().replace('\r', ' ').replace('\n', ' ').replace('\t', ' '));
            return DispatchResult.consumed();
        }

        /**
         * Draws the label and the field, and shows the cursor at the end of the text if focused.
         *
         * <p>The field shows the end of the text when it is longer than the field.</p>
         *
         * @param screen  the buffer to draw into; must not be {@code null}
         * @param row     the row to draw on
         * @param theme   the theme to draw with; must not be {@code null}
         * @param focused whether this field has the focus
         */
        private void render(@NotNull final ScreenBuffer screen, final int row, @NotNull final Theme theme,
                            final boolean focused) {
            final Style base = theme.baseStyle();
            final int fieldX = 12;
            final int fieldWidth = 30;
            screen.putString(2, row, this.label, focused ? base.withForeground(theme.accent()).withBold(true) : base);
            screen.fill(fieldX, row, fieldWidth, 1, new Cell(" ", base.withReverse(true).withDim(!focused)));
            String shown = this.text.toString();
            while (TextWidth.of(shown) > fieldWidth - 1) {
                shown = shown.substring(shown.offsetByCodePoints(0, 1));
            }
            final int end = screen.putString(fieldX, row, shown, base.withReverse(true).withDim(!focused));
            if (focused && end < screen.width() && row >= 0 && row < screen.height()) {
                screen.setCursor(new Position(end, row));
            }
        }
    }

    /**
     * The bottom view: a form of three fields, its shortcuts, and the result of the last dialog.
     *
     * <p>Mutated only by the view stack on the event loop thread.</p>
     */
    private static final class Home implements View {

        /**
         * The fields in traversal order.
         */
        @NotNull
        private final List<TextField> fields =
                List.of(new TextField("Name"), new TextField("Email"), new TextField("City"));

        /**
         * The focus of the form.
         */
        @NotNull
        private final FocusRing focus = new FocusRing();

        /**
         * The shortcuts; their actions push views through {@link #context}.
         */
        @NotNull
        private final Keymap<Supplier<Cmd>> keymap = new Keymap<>();

        /**
         * The context of the current stay; {@code null} until entered.
         */
        @Nullable
        private ViewContext context;

        /**
         * What the last dialog reported.
         */
        @NotNull
        private String lastResult = "none yet";

        /**
         * The number of toasts shown so far, used in their text.
         */
        private int toasts;

        /**
         * Creates the view and binds its shortcuts.
         */
        private Home() {
            this.keymap.bind(new KeyEvent.CharKey('o', Modifiers.CONTROL), "open dialog", () -> {
                stack().push(new Dialog(result -> this.lastResult = result));
                return Cmd.none();
            });
            this.keymap.bind(new KeyEvent.CharKey('t', Modifiers.CONTROL), "show toast", () -> {
                this.toasts++;
                stack().push(new Toast("Toast #" + this.toasts));
                return Cmd.none();
            });
            this.keymap.bind(new KeyEvent.CharKey('c', Modifiers.CONTROL), "quit", Cmd::quit);
        }

        /**
         * Returns the stack of the current stay.
         *
         * @return the stack; never {@code null}
         * @throws IllegalStateException if the view has not been entered
         */
        @NotNull
        private ViewStack stack() {
            if (this.context == null) {
                throw new IllegalStateException("home view has not been entered");
            }
            return this.context.stack();
        }

        /**
         * Remembers the context and puts the fields into the focus ring, focusing the first.
         *
         * @param context the handle of this stay; never {@code null}
         * @return the focus commands; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onEnter(@NotNull final ViewContext context) {
            this.context = context;
            Cmd command = Cmd.none();
            for (final TextField field : this.fields) {
                if (!this.focus.contains(field)) {
                    command = Cmd.batch(command, this.focus.add(field));
                }
            }
            return command;
        }

        /**
         * Checks the shortcuts first, then hands input to the focused field.
         *
         * @param msg the message; never {@code null}
         * @return the result of the shortcut or the field; never {@code null}
         */
        @Override
        @NotNull
        public DispatchResult handle(@NotNull final Msg msg) {
            if (msg instanceof Msg.Input(KeyEvent key)) {
                final DispatchResult shortcut = Keymap.dispatch(this.keymap, key);
                if (shortcut.isConsumed()) {
                    return shortcut;
                }
            }
            if (msg instanceof Msg.Input(InputEvent event)) {
                return this.focus.dispatch(event);
            }
            return DispatchResult.ignored();
        }

        /**
         * Draws the whole screen: title, fields, dialog result and the help line.
         *
         * @param screen the buffer to draw into; never {@code null}
         */
        @Override
        public void render(@NotNull final ScreenBuffer screen) {
            final Theme theme = AetherContext.current().theme();
            final Style base = theme.baseStyle();
            screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", base));
            screen.putString(2, 1, "Aether TUI view stack demo", base.withForeground(theme.accent()).withBold(true));
            for (int index = 0; index < this.fields.size(); index++) {
                final TextField field = this.fields.get(index);
                field.render(screen, 3 + 2 * index, theme, this.focus.focused().orElse(null) == field);
            }
            screen.putString(2, 10, "last dialog result: " + this.lastResult, base);
            final StringBuilder help = new StringBuilder("Tab/Shift+Tab focus");
            for (final KeyBinding<Supplier<Cmd>> binding : this.keymap.bindings()) {
                help.append("   ").append(keyName(binding.trigger())).append(' ').append(binding.description());
            }
            screen.putString(2, 12, help.toString(), base.withDim(true));
        }
    }

    /**
     * A clickable button of the dialog.
     *
     * <p>Mutated only on the event loop thread, by the dialog's hover tracker and the dialog.</p>
     */
    private static final class Button implements Hoverable {

        /**
         * The text of the button, including its brackets.
         */
        @NotNull
        private final String text;

        /**
         * The screen cells the button occupies, updated by the dialog's layout.
         */
        @NotNull
        private Region bounds = new Region(0, 0, 0, 0);

        /**
         * Whether the pointer is over the button.
         */
        private boolean hovered;

        /**
         * Whether the click flash is showing.
         */
        private boolean flashing;

        /**
         * Creates a button.
         *
         * @param text the text including its brackets; must not be {@code null}
         */
        private Button(@NotNull final String text) {
            this.text = text;
        }

        /**
         * Returns whether a cell lies on the button.
         *
         * @param x the zero-based column
         * @param y the zero-based row
         * @return {@code true} if the cell is inside {@link #bounds}
         */
        @Override
        public boolean contains(final int x, final int y) {
            return this.bounds.contains(x, y);
        }

        /**
         * Highlights the button.
         *
         * @return {@link Cmd#none()}; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onHoverEnter() {
            this.hovered = true;
            return Cmd.none();
        }

        /**
         * Removes the highlight.
         *
         * @return {@link Cmd#none()}; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onHoverExit() {
            this.hovered = false;
            return Cmd.none();
        }

        /**
         * Starts the click flash on a left click and schedules its end.
         *
         * @param event the press; never {@code null}
         * @return the tick that ends the flash, or {@link Cmd#none()} for other buttons or a second
         *         click during the flash; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onClick(@NotNull final MouseEvent event) {
            if (event.button() != MouseEvent.Button.LEFT || this.flashing) {
                return Cmd.none();
            }
            this.flashing = true;
            return Cmd.tick(FLASH, at -> new FlashEnded(this));
        }

        /**
         * Draws the button at its bounds.
         *
         * @param screen the buffer to draw into; must not be {@code null}
         * @param theme  the theme to draw with; must not be {@code null}
         */
        private void render(@NotNull final ScreenBuffer screen, @NotNull final Theme theme) {
            final Style base = theme.baseStyle();
            final Style style = this.flashing ? base.withBackground(theme.accent()).withBold(true)
                    : this.hovered ? base.withReverse(true) : base.withForeground(theme.accent());
            screen.putString(this.bounds.x(), this.bounds.y(), this.text, style);
        }
    }

    /**
     * A modal confirmation dialog drawn over the home view, with two hoverable buttons.
     *
     * <p>Mutated only by the view stack on the event loop thread.</p>
     */
    private static final class Dialog implements View {

        /**
         * The width of the dialog box in columns.
         */
        private static final int WIDTH = 36;

        /**
         * The height of the dialog box in rows.
         */
        private static final int HEIGHT = 7;

        /**
         * The Esc key without modifiers, which closes the dialog.
         */
        @NotNull
        private static final KeyEvent ESCAPE =
                new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.NONE);

        /**
         * The button that confirms.
         */
        @NotNull
        private final Button ok = new Button("[ OK ]");

        /**
         * The button that cancels.
         */
        @NotNull
        private final Button cancel = new Button("[ Cancel ]");

        /**
         * Tracks the pointer over the two buttons.
         */
        @NotNull
        private final HoverTracker hover = new HoverTracker();

        /**
         * Receives the dialog's result when it closes.
         */
        @NotNull
        private final Consumer<String> onResult;

        /**
         * The context of the current stay; {@code null} until entered.
         */
        @Nullable
        private ViewContext context;

        /**
         * Creates the dialog.
         *
         * @param onResult receives {@code "OK"}, {@code "Cancel"} or {@code "Esc"} when the dialog
         *                 closes; must not be {@code null}
         */
        private Dialog(@NotNull final Consumer<String> onResult) {
            this.onResult = onResult;
            this.hover.register(this.ok);
            this.hover.register(this.cancel);
        }

        /**
         * Remembers the context.
         *
         * @param context the handle of this stay; never {@code null}
         * @return {@link Cmd#none()}; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onEnter(@NotNull final ViewContext context) {
            this.context = context;
            return Cmd.none();
        }

        /**
         * Ends the hover, because a covered dialog receives no mouse events.
         *
         * @return the exit command of the hovered button, if any; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onSuspend() {
            return this.hover.clear();
        }

        /**
         * Handles Esc, mouse events and the end of a click flash; ignores everything else.
         *
         * @param msg the message; never {@code null}
         * @return the result of the handling; never {@code null}
         */
        @Override
        @NotNull
        public DispatchResult handle(@NotNull final Msg msg) {
            if (msg instanceof Msg.Input(KeyEvent key) && key.equals(ESCAPE)) {
                close("Esc");
                return DispatchResult.consumed();
            }
            if (msg instanceof Msg.Input(MouseEvent mouse)) {
                layout(region());
                return this.hover.handle(mouse);
            }
            if (msg instanceof FlashEnded(Button button) && (button == this.ok || button == this.cancel)) {
                button.flashing = false;
                close(button == this.ok ? "OK" : "Cancel");
                return DispatchResult.consumed();
            }
            return DispatchResult.ignored();
        }

        /**
         * Draws the framed box centered on the screen and the two buttons inside it.
         *
         * @param screen the buffer to draw into; never {@code null}
         */
        @Override
        public void render(@NotNull final ScreenBuffer screen) {
            final Theme theme = AetherContext.current().theme();
            final Style base = theme.baseStyle();
            final Style border = base.withForeground(theme.accent());
            final ScreenBuffer box = new ScreenBuffer(WIDTH, HEIGHT);
            box.fill(0, 0, WIDTH, HEIGHT, new Cell(" ", base));
            box.putString(0, 0, "+" + "-".repeat(WIDTH - 2) + "+", border);
            box.putString(0, HEIGHT - 1, "+" + "-".repeat(WIDTH - 2) + "+", border);
            for (int row = 1; row < HEIGHT - 1; row++) {
                box.putString(0, row, "|", border);
                box.putString(WIDTH - 1, row, "|", border);
            }
            final String title = "Hover and click a button";
            box.putString(Layout.offset(WIDTH, TextWidth.of(title), Align.CENTER), 2, title, base.withBold(true));
            final Region dialog = Layout.drawCentered(screen, box.toFrame());
            layout(dialog);
            this.ok.render(screen, theme);
            this.cancel.render(screen, theme);
        }

        /**
         * Returns {@code false}: the home view stays visible behind the dialog.
         *
         * @return {@code false}
         */
        @Override
        public boolean isOpaque() {
            return false;
        }

        /**
         * Returns {@link MouseMode#ALL_MOTION}, which hover needs.
         *
         * @return {@link MouseMode#ALL_MOTION}; never {@code null}
         */
        @Override
        @NotNull
        public MouseMode mouseMode() {
            return MouseMode.ALL_MOTION;
        }

        /**
         * Returns the region the dialog box covers for the latest screen size.
         *
         * <p>Computed exactly as {@link Layout#drawCentered} places the box, so hit tests made
         * before the next render agree with what is on screen.</p>
         *
         * @return the region; never {@code null}
         */
        @NotNull
        private Region region() {
            final ViewContext current = Objects.requireNonNull(this.context, "context");
            return Layout.center(new Region(0, 0, current.columns(), current.rows()), WIDTH, HEIGHT);
        }

        /**
         * Places the buttons on the second-to-last row of the dialog box.
         *
         * @param dialog the region the box covers; must not be {@code null}
         */
        private void layout(@NotNull final Region dialog) {
            final Region inner = new Region(dialog.x() + 4, dialog.y() + 1, Math.max(0, dialog.width() - 8),
                    Math.max(0, dialog.height() - 2));
            this.ok.bounds = Layout.place(inner, TextWidth.of(this.ok.text), 1, Align.START, Align.END);
            this.cancel.bounds = Layout.place(inner, TextWidth.of(this.cancel.text), 1, Align.END, Align.END);
        }

        /**
         * Reports the result and removes the dialog from the stack.
         *
         * @param result the result to report; must not be {@code null}
         */
        private void close(@NotNull final String result) {
            if (this.context != null && this.context.close()) {
                this.onResult.accept(result);
            }
        }
    }

    /**
     * A short notice in the bottom-right corner that closes itself.
     *
     * <p>Mutated only by the view stack on the event loop thread.</p>
     */
    private static final class Toast implements View {

        /**
         * The text shown.
         */
        @NotNull
        private final String text;

        /**
         * The context of the current stay; {@code null} until entered.
         */
        @Nullable
        private ViewContext context;

        /**
         * Creates a toast.
         *
         * @param text the text to show; must not be {@code null}
         */
        private Toast(@NotNull final String text) {
            this.text = text;
        }

        /**
         * Remembers the context and schedules the toast's own end.
         *
         * @param context the handle of this stay; never {@code null}
         * @return the tick that hides the toast; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onEnter(@NotNull final ViewContext context) {
            this.context = context;
            return Cmd.tick(TOAST_TIME, (Instant at) -> new HideToast(this));
        }

        /**
         * Closes the toast when its own hide message arrives; ignores everything else, so keys
         * reach the view below.
         *
         * @param msg the message; never {@code null}
         * @return consumed for this toast's hide message, ignored otherwise; never {@code null}
         */
        @Override
        @NotNull
        public DispatchResult handle(@NotNull final Msg msg) {
            if (msg instanceof HideToast(Toast toast) && toast == this) {
                if (this.context != null) {
                    this.context.close();
                }
                return DispatchResult.consumed();
            }
            return DispatchResult.ignored();
        }

        /**
         * Draws the toast in the bottom-right corner of the screen.
         *
         * @param screen the buffer to draw into; never {@code null}
         */
        @Override
        public void render(@NotNull final ScreenBuffer screen) {
            final Theme theme = AetherContext.current().theme();
            final String line = " " + this.text + " ";
            final ScreenBuffer box = new ScreenBuffer(TextWidth.of(line), 1);
            box.putString(0, 0, line, theme.baseStyle().withBackground(theme.success()).withBold(true));
            Layout.draw(screen, box.toFrame(), Align.END, Align.END);
        }

        /**
         * Returns {@code false}: keys pass through to the view below.
         *
         * @return {@code false}
         */
        @Override
        public boolean isModal() {
            return false;
        }

        /**
         * Returns {@code false}: the views below stay visible.
         *
         * @return {@code false}
         */
        @Override
        public boolean isOpaque() {
            return false;
        }
    }
}
