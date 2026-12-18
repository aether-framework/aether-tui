package de.splatgames.aether.tui.examples;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Keymap;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.view.ViewStack;
import de.splatgames.aether.tui.widgets.TextInput;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.io.IOException;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * A small chat-like form built from two {@link TextInput}s in a {@link FocusRing}.
 *
 * <p>The demo shows the text input in a real terminal:</p>
 * <ul>
 *   <li>the <b>name</b> field has a placeholder; its change listener keeps the number of characters
 *       of the name up to date in the title line, so typing an accented letter, a flag or an emoji
 *       family counts as one character each;</li>
 *   <li>the <b>message</b> field has a placeholder; its submit listener appends
 *       {@code name: message} to a short history and clears the field, from inside the listener;</li>
 *   <li>Tab and Shift+Tab move the focus between the fields, and the focused field shows the
 *       terminal cursor; pasted text lands in the focused field with line breaks turned into
 *       spaces; text wider than its field scrolls horizontally with the cursor;</li>
 *   <li>readline-style keys work in both fields: Ctrl+A, Ctrl+E, Ctrl+W, Ctrl+U, Ctrl+K,
 *       Ctrl+Left and Ctrl+Right;</li>
 *   <li>the view's {@link Keymap} binds Ctrl+C and Esc to quit; it is checked before the focus
 *       ring, so both work whichever field has the focus.</li>
 * </ul>
 *
 * <h2>Running</h2>
 * <p>Build with {@code mvn -B clean verify}, then run from the repository root in a real
 * terminal:</p>
 * <pre>{@code
 * CP=aether-tui-terminal/target/classes:aether-tui-engine/target/classes
 * CP=$CP:aether-tui-api/target/classes:aether-tui-widgets/target/classes:aether-tui-examples/target/classes
 * java --enable-native-access=ALL-UNNAMED -cp "$CP" de.splatgames.aether.tui.examples.TextInputDemo
 * }</pre>
 *
 * @author Erik Pförtner
 * @see TextInput
 * @see FocusRing
 * @see Keymap
 * @since 0.1.0
 */
public final class TextInputDemo {

    /**
     * The number of history lines kept; older lines are dropped.
     */
    private static final int HISTORY_LIMIT = 8;

    /**
     * The columns in front of each field: a margin of two and the longer label {@code "Message: "}.
     */
    private static final int LABEL_COLUMNS = 11;

    /**
     * Prevents instantiation; the demo is only reachable through {@link #main(String[])}.
     */
    private TextInputDemo() {
    }

    /**
     * Runs the demo until Ctrl+C, Esc or end of input.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInputDemo.main(new String[0]);
     * }</pre>
     *
     * @param args ignored
     * @throws IOException if standard input or output is not a terminal, or terminal I/O fails
     */
    @Blocking
    public static void main(@NotNull final String[] args) throws IOException {
        final ViewStack stack = new ViewStack();
        stack.push(new ChatView());
        try (Terminal terminal = Terminal.open();
             EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(stack);
        }
    }

    /**
     * Counts the user-perceived characters of a text.
     *
     * <p>Counted by extended grapheme cluster, the unit the text input edits in, so the title agrees
     * with the number of Backspace presses that would empty the field.</p>
     *
     * @param text the text to count; must not be {@code null}
     * @return the number of grapheme clusters, never negative
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    private static int characters(@NotNull final String text) {
        final BreakIterator iterator = BreakIterator.getCharacterInstance(Locale.ROOT);
        iterator.setText(text);
        int count = 0;
        iterator.first();
        while (iterator.next() != BreakIterator.DONE) {
            count++;
        }
        return count;
    }

    /**
     * The only view: a title, the two fields, the message history and a help line.
     *
     * <p>Mutated only by the view stack and the listeners of its inputs, all on the event loop
     * thread.</p>
     */
    private static final class ChatView implements View {

        /**
         * The field for the sender's name.
         */
        @NotNull
        private final TextInput name = new TextInput();

        /**
         * The field for the message; Enter sends it.
         */
        @NotNull
        private final TextInput message = new TextInput();

        /**
         * The focus of the two fields.
         */
        @NotNull
        private final FocusRing focus = new FocusRing();

        /**
         * The quit shortcuts, checked before the focus ring.
         */
        @NotNull
        private final Keymap<Supplier<Cmd>> keymap = new Keymap<>();

        /**
         * The sent messages, oldest first, at most {@link #HISTORY_LIMIT} of them.
         */
        @NotNull
        private final List<String> history = new ArrayList<>();

        /**
         * The number of characters of the name, kept current by the name field's change listener.
         */
        private int nameCharacters;

        /**
         * Creates the view, configures both inputs and binds the shortcuts.
         */
        private ChatView() {
            this.name.setPlaceholder("Your name");
            this.name.onChange(text -> {
                this.nameCharacters = characters(text);
                return Cmd.none();
            });
            this.message.setPlaceholder("Type a message and press Enter");
            this.message.onSubmit(text -> {
                final String sender = this.name.text().isEmpty() ? "anonymous" : this.name.text();
                this.history.add(sender + ": " + text);
                while (this.history.size() > HISTORY_LIMIT) {
                    this.history.remove(0);
                }
                this.message.setText("");
                return Cmd.none();
            });
            this.keymap.bind(new KeyEvent.CharKey('c', Modifiers.CONTROL), "quit", Cmd::quit);
            this.keymap.bind(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.NONE), "quit",
                    Cmd::quit);
        }

        /**
         * Puts both fields into the focus ring; the name field receives the focus.
         *
         * @param context the handle of this stay; never {@code null}
         * @return the focus commands of both fields; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onEnter(@NotNull final ViewContext context) {
            return Cmd.batch(this.focus.add(this.name), this.focus.add(this.message));
        }

        /**
         * Checks the quit shortcuts first, then hands keys and pastes to the focused field.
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
         * Draws the title, both fields with their labels, the history and the help line.
         *
         * <p>Rows that do not fit on a small screen are left out.</p>
         *
         * @param screen the buffer to draw into; never {@code null}
         */
        @Override
        public void render(@NotNull final ScreenBuffer screen) {
            final Theme theme = AetherContext.current().theme();
            final Style base = theme.baseStyle();
            screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", base));
            screen.putString(2, 0, "Aether TUI text input demo - name has " + this.nameCharacters + " characters",
                    base.withForeground(theme.accent()).withBold(true));
            final int fieldWidth = Math.max(0, screen.width() - LABEL_COLUMNS - 2);
            drawField(screen, theme, 2, "Name:", this.name, fieldWidth);
            drawField(screen, theme, 4, "Message:", this.message, fieldWidth);
            screen.putString(2, 6, "History:", base.withBold(true));
            for (int index = 0; index < this.history.size(); index++) {
                screen.putString(4, 7 + index, this.history.get(index), base);
            }
            screen.putString(2, 8 + HISTORY_LIMIT,
                    "Tab/Shift+Tab focus   Enter send   Ctrl+W/U/K delete   Ctrl+C/Esc quit", base.withDim(true));
        }

        /**
         * Draws one label and its field on a row, if the row lies on the screen.
         *
         * <p>The label is highlighted while its field has the focus; the field draws its own cursor.</p>
         *
         * @param screen     the buffer to draw into; must not be {@code null}
         * @param theme      the theme to draw with; must not be {@code null}
         * @param row        the row of the label and the field
         * @param label      the label text; must not be {@code null}
         * @param input      the field; must not be {@code null}
         * @param fieldWidth the number of columns of the field; must not be negative
         */
        private void drawField(@NotNull final ScreenBuffer screen, @NotNull final Theme theme, final int row,
                               @NotNull final String label, @NotNull final TextInput input,
                               @Range(from = 0, to = Integer.MAX_VALUE) final int fieldWidth) {
            if (row >= screen.height()) {
                return;
            }
            final Style base = theme.baseStyle();
            screen.putString(2, row, label, input.isFocused() ? base.withForeground(theme.accent()).withBold(true)
                    : base);
            input.render(screen, new Region(LABEL_COLUMNS, row, fieldWidth, 1), theme);
        }
    }
}
