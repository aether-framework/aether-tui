package de.splatgames.aether.tui.widgets;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Position;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.TextWidth;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Focusable;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.widgets.internal.GraphemeLine;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;

import java.util.Objects;
import java.util.function.Function;

/**
 * A single-line text field: typing, cursor movement and deletion by user-perceived character,
 * bracketed paste, horizontal scrolling and a placeholder.
 *
 * <p>A {@code TextInput} is a mutable component. It becomes a member of its view's {@link FocusRing},
 * which hands it keys and pastes while it has the focus, and the view calls
 * {@link #render(ScreenBuffer, Region, Theme)} every frame with the one-row region the field
 * occupies. What happens to the text - a search as you type, sending a chat line - is reported
 * outward through two listeners, {@link #onChange(Function)} and {@link #onSubmit(Function)}, whose
 * returned {@link Cmd} becomes the result of the key or paste that caused the event.</p>
 *
 * <h2>Editing Units</h2>
 * <p>The text is edited by extended grapheme cluster, not by {@code char} or code point: one Left
 * press steps over an accented letter written as two code points, a flag or a whole emoji family,
 * and one Backspace deletes it completely. Positions on screen are display columns measured with
 * {@link TextWidth}, the rules {@link ScreenBuffer} draws with: an ideograph or emoji takes two
 * columns, a combining mark or zero-width space none. {@link #cursor()} is nevertheless reported as a
 * UTF-16 index into {@link #text()}, always on a cluster boundary, so it can be used with
 * {@link String#substring(int, int)}.</p>
 *
 * <h2>Keys</h2>
 * <table class="striped">
 *   <caption>Keys a text input handles; every other key is ignored</caption>
 *   <thead>
 *     <tr><th scope="col">Key</th><th scope="col">Action</th></tr>
 *   </thead>
 *   <tbody>
 *     <tr><td>a printable character, without or with Shift</td><td>insert it at the cursor</td></tr>
 *     <tr><td>Backspace, Ctrl+H</td><td>delete the character before the cursor</td></tr>
 *     <tr><td>Delete</td><td>delete the character at the cursor</td></tr>
 *     <tr><td>Left, Right</td><td>move one character</td></tr>
 *     <tr><td>Ctrl+Left, Alt+Left</td><td>move to the start of the previous word</td></tr>
 *     <tr><td>Ctrl+Right, Alt+Right</td><td>move to the end of the next word</td></tr>
 *     <tr><td>Home, Ctrl+A</td><td>move to the start</td></tr>
 *     <tr><td>End, Ctrl+E</td><td>move to the end</td></tr>
 *     <tr><td>Ctrl+W, Alt+Backspace</td><td>delete from the start of the previous word to the
 *         cursor</td></tr>
 *     <tr><td>Ctrl+U</td><td>delete from the start to the cursor</td></tr>
 *     <tr><td>Ctrl+K</td><td>delete from the cursor to the end</td></tr>
 *     <tr><td>Enter</td><td>call the submit listener; ignored if there is none</td></tr>
 *   </tbody>
 * </table>
 * <p>A handled key is consumed even when it changes nothing, such as Left at the start. Everything
 * else is ignored - a printable character typed with Alt or Meta, Ctrl letters not listed, Tab and
 * Shift+Tab, Up, Down, Page Up, Page Down, Escape, Insert, function keys and the listed keys with
 * other modifiers - so the ring uses Tab for focus traversal, and a view's own bindings for such keys
 * keep working. A word is a run
 * of characters that are not white space; the no-break space counts as white space. Because a
 * view's {@link de.splatgames.aether.tui.view.Keymap} is checked before its focus ring, a shortcut
 * bound to one of the keys above wins over the text input.</p>
 *
 * <h2>Paste</h2>
 * <p>{@link #handlePaste(PasteEvent)} inserts the pasted text at the cursor as one edit. A single line
 * cannot hold line breaks, so the text is sanitized first: CR LF, CR, LF, NEL, the line and paragraph
 * separators U+2028 and U+2029, and Tab each become one space; every other control character,
 * {@code ESC} included, is removed; an unpaired surrogate becomes U+FFFD. The same rules apply to
 * {@link #setText(String)} and {@link #setPlaceholder(String)}.</p>
 *
 * <h2>Scrolling</h2>
 * <p>When the text is wider than the region, the field shows a window of it that follows the cursor.
 * The window is sticky: it moves only when the cursor would leave it, so moving the cursor inside the
 * visible part does not slide the text. At the end of the text the last column of the region stays
 * free for the cursor. When the text shrinks - a deletion at the end - the window moves left so that
 * no column is wasted while text is hidden on the left. A resize can move the window as well: a wider
 * region can likewise pull it left, while a narrower region can instead push it right, to keep the
 * cursor inside the window. The window always starts at the start of a character; a wide character cut
 * by the right edge of the region is not drawn and its columns stay blank.</p>
 *
 * <h2>Placeholder</h2>
 * <p>While the text is empty and a placeholder is set, the placeholder is drawn dimmed from the start
 * of the region, clipped with the same rule as the text. It is never part of {@link #text()}.</p>
 *
 * <h2>Listeners</h2>
 * <ul>
 *   <li>{@link #onChange(Function)} - called once for each key or paste that changes the text, with
 *       the new text; not for cursor movement, not for a no-op such as Backspace at the start;</li>
 *   <li>{@link #onSubmit(Function)} - called for Enter, with the current text.</li>
 * </ul>
 * <p>A listener is called synchronously, on the calling thread, from inside
 * {@link #handleKey(KeyEvent)} or {@link #handlePaste(PasteEvent)}, after the text and cursor have
 * changed. Its command becomes the {@link DispatchResult.Consumed} the handler returns. Nothing of the
 * input is read or written after the listener returns, so the listener may call
 * {@link #setText(String)} or {@link #setCursor(int)}, for example to clear the field on submit. A
 * listener returning {@code null} makes the handler throw {@link NullPointerException} with the
 * message {@code "onChange listener returned null"} or {@code "onSubmit listener returned null"}; an
 * exception thrown by a listener propagates. In both cases the edit stays applied. The programmatic
 * setters never call a listener. Registering a listener replaces the previous one.</p>
 *
 * <h2>Using It From a View</h2>
 * <pre>{@code
 * final class ChatView implements View {
 *     private final TextInput input = new TextInput();
 *     private final FocusRing focus = new FocusRing();
 *     private final List<String> lines = new ArrayList<>();
 *
 *     ChatView() {
 *         input.setPlaceholder("Say something and press Enter");
 *         input.onSubmit(text -> {
 *             lines.add(text);
 *             input.setText("");                     // allowed: nothing is written after the listener
 *             return Cmd.none();
 *         });
 *     }
 *
 *     @Override
 *     public Cmd onEnter(ViewContext context) {
 *         return focus.contains(input) ? Cmd.none() : focus.add(input);
 *     }
 *
 *     @Override
 *     public DispatchResult handle(Msg msg) {
 *         if (msg instanceof Msg.Input(InputEvent event)) {
 *             return focus.dispatch(event);          // keys and pastes reach the input
 *         }
 *         return DispatchResult.ignored();
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         Theme theme = AetherContext.current().theme();
 *         screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", theme.baseStyle()));
 *         for (int row = 0; row < lines.size() && row < screen.height() - 1; row++) {
 *             screen.putString(0, row, lines.get(row), theme.baseStyle());
 *         }
 *         if (screen.height() > 0) {
 *             input.render(screen, new Region(0, screen.height() - 1, screen.width(), 1), theme);
 *         }
 *     }
 * }
 * }</pre>
 *
 * <h2>Using It From a TeaView</h2>
 * <p>A {@link de.splatgames.aether.tui.view.TeaView} keeps the input beside its model and translates
 * what the input means into its own messages synchronously in {@code route}, before the input sees
 * the key:</p>
 * <pre>{@code
 * sealed interface ChatMsg extends Msg {
 *     record Send(String text) implements ChatMsg { }
 * }
 *
 * record ChatModel(List<String> lines) { }
 *
 * final class Chat implements TeaView<ChatModel, ChatMsg> {
 *     private static final KeyEvent ENTER = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ENTER, Modifiers.NONE);
 *     private final TextInput input = new TextInput();
 *     private final FocusRing focus = new FocusRing();
 *
 *     @Override
 *     public Next<ChatModel> init(ViewContext context) {
 *         Cmd focused = focus.contains(input) ? Cmd.none() : focus.add(input);
 *         return Next.of(new ChatModel(List.of()), focused);
 *     }
 *
 *     @Override
 *     public Route<ChatMsg> route(ChatModel model, Msg msg) {
 *         return switch (msg) {
 *             case ChatMsg own -> Route.update(own);
 *             case Msg.Input(KeyEvent key) when key.equals(ENTER) && focus.focused().orElse(null) == input -> {
 *                 String text = input.text();
 *                 input.setText("");
 *                 yield Route.update(new ChatMsg.Send(text));
 *             }
 *             case Msg.Input(InputEvent event) -> Route.from(focus.dispatch(event));
 *             default -> Route.ignore();
 *         };
 *     }
 *
 *     @Override
 *     public Next<ChatModel> update(ChatModel model, ChatMsg msg) {
 *         return switch (msg) {
 *             case ChatMsg.Send(String text) -> {
 *                 List<String> lines = new ArrayList<>(model.lines());
 *                 lines.add(text);
 *                 yield Next.of(new ChatModel(List.copyOf(lines)));
 *             }
 *         };
 *     }
 *
 *     @Override
 *     public void render(ChatModel model, ScreenBuffer screen) {
 *         Theme theme = AetherContext.current().theme();
 *         for (int row = 0; row < model.lines().size() && row < screen.height() - 1; row++) {
 *             screen.putString(0, row, model.lines().get(row), theme.baseStyle());
 *         }
 *         if (screen.height() > 0) {
 *             input.render(screen, new Region(0, screen.height() - 1, screen.width(), 1), theme);
 *         }
 *     }
 * }
 * }</pre>
 * <p>Do not turn a listener's event into a message with {@code Cmd.tick(Duration.ZERO, ...)}: such a
 * message is delivered after all input already queued, so keys typed right after Enter would be
 * handled before the "sent" message - and a field cleared in {@code update} would erase them.</p>
 *
 * <h2>Performance Notes</h2>
 * <p>An edit segments only the text around it again; the rest of the index is copied, so a key in a
 * line of millions of characters costs a copy of the line, not a new segmentation of it. A paste is
 * one edit however long it is. Cursor movement is constant time apart from word movement, which is
 * linear in the distance moved. {@link #render(ScreenBuffer, Region, Theme)} costs one binary search
 * per drawn column and allocates one string per drawn character.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. A text input is confined to the thread that runs its view - in an application
 * the event loop thread. No thread check is made. Other threads post a message to the event loop
 * instead of calling it.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * TextInput search = new TextInput();
 * search.setPlaceholder("Filter packages");
 * search.onChange(text -> Cmd.run(() -> index.find(text), Results::new, SearchFailed::new));
 *
 * DispatchResult typed = search.handleKey(new KeyEvent.CharKey('j', Modifiers.NONE));
 * // search.text() is "j"; typed carries the Cmd.run of the change listener
 *
 * ScreenBuffer screen = new ScreenBuffer(40, 1);
 * search.onFocusGained();
 * search.render(screen, new Region(2, 0, 20, 1), Theme.dark());
 * // "j" at column 2, the cursor at column 3
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Focusable
 * @see FocusRing
 * @see TextWidth
 * @since 0.1.0
 */
public final class TextInput implements Focusable {

    /**
     * The current text, always sanitized, with its cluster and column index.
     *
     * <p>Replaced as a whole by every edit. Confined to the event loop thread.</p>
     */
    @NotNull
    private GraphemeLine line = GraphemeLine.of("");

    /**
     * The cursor as a cluster position of {@link #line}, in {@code [0, line.clusterCount()]}.
     *
     * <p>A cluster position rather than a string index, so the cursor can never sit inside a
     * character. Confined to the event loop thread.</p>
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    private int cursorCluster;

    /**
     * The sanitized placeholder with its index; an empty line means no placeholder.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @NotNull
    private GraphemeLine placeholderLine = GraphemeLine.of("");

    /**
     * Whether this input has the focus of its ring.
     *
     * <p>Set by {@link #onFocusGained()} and cleared by {@link #onFocusLost()}. Confined to the event
     * loop thread.</p>
     */
    private boolean focused;

    /**
     * The display column of the text shown at the left edge of the region.
     *
     * <p>Presentation state: kept between frames so the visible window is sticky, and corrected by
     * {@link #render(ScreenBuffer, Region, Theme)} after edits and resizes, after which it is the
     * column of a cluster start. Confined to the event loop thread.</p>
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    private int scrollColumn;

    /**
     * The listener for changes of the text; {@code null} while none is registered.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @Nullable
    private Function<? super String, ? extends Cmd> changeListener;

    /**
     * The listener for Enter; {@code null} while none is registered, in which case Enter is ignored.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @Nullable
    private Function<? super String, ? extends Cmd> submitListener;

    /**
     * Creates an empty, unfocused text input.
     *
     * <p>The text and the placeholder are empty, the cursor is at {@code 0}, and no listener is
     * registered.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInput name = new TextInput();
     * name.setPlaceholder("Your name");
     * }</pre>
     */
    public TextInput() {
    }

    /**
     * Returns the current text.
     *
     * <p>The text never contains a control character, a line break or an unpaired surrogate; see
     * the sanitizing rules in the class documentation.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInput input = new TextInput();
     * input.setText("a\nb");
     * input.text();   // "a b"
     * }</pre>
     *
     * @return the text; empty if nothing was entered; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public String text() {
        return this.line.text();
    }

    /**
     * Replaces the text and moves the cursor to its end.
     *
     * <p>The text is sanitized: line breaks and Tab become spaces, other control characters are
     * removed, unpaired surrogates become U+FFFD. No listener is called, so a listener may use this
     * method - for example to clear the input on submit - without triggering itself.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInput path = new TextInput();
     * path.setText(System.getProperty("user.home"));
     * boolean atEnd = path.cursor() == path.text().length();   // true
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>The visible window is not moved here; the next render moves it so that the cursor is
     * visible.</p>
     *
     * @param text the new text; must not be {@code null}, may be empty
     * @throws NullPointerException if {@code text} is {@code null}; the message is {@code "text"}
     */
    public void setText(@NotNull final String text) {
        Objects.requireNonNull(text, "text");
        this.line = GraphemeLine.of(GraphemeLine.sanitize(text));
        this.cursorCluster = this.line.clusterCount();
    }

    /**
     * Returns the cursor position as a UTF-16 index into {@link #text()}.
     *
     * <p>The index always lies on a character boundary: {@code 0} before the first character,
     * {@code text().length()} after the last.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInput input = new TextInput();
     * input.setText("😀x");
     * input.handleKey(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.HOME, Modifiers.NONE));
     * input.handleKey(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.RIGHT, Modifiers.NONE));
     * input.cursor();   // 2: after the emoji, which is a surrogate pair
     * }</pre>
     *
     * @return the cursor index, in {@code [0, text().length()]}
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int cursor() {
        return this.line.start(this.cursorCluster);
    }

    /**
     * Moves the cursor to a UTF-16 index into {@link #text()}.
     *
     * <p>An index inside a character - between the code points of an accented letter, or between
     * the two halves of a surrogate pair - moves the cursor to the start of that character. No
     * listener is called.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInput input = new TextInput();
     * input.setText("hello world");
     * input.setCursor(5);            // between "hello" and " world"
     * input.setCursor(input.text().length());
     * }</pre>
     *
     * @param index the new cursor index, {@code 0 <= index <= text().length()}
     * @throws IllegalArgumentException if {@code index} is negative or greater than the length of the
     *                                  text; the message is
     *                                  {@code "index out of range [0, <length>]: <index>"}
     */
    public void setCursor(@Range(from = 0, to = Integer.MAX_VALUE) final int index) {
        final int length = this.line.text().length();
        if (index < 0 || index > length) {
            throw new IllegalArgumentException("index out of range [0, " + length + "]: " + index);
        }
        this.cursorCluster = this.line.floorCluster(index);
    }

    /**
     * Returns the placeholder shown while the text is empty.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInput input = new TextInput();
     * input.placeholder();   // ""
     * }</pre>
     *
     * @return the sanitized placeholder; empty if none is set; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public String placeholder() {
        return this.placeholderLine.text();
    }

    /**
     * Sets the placeholder shown, dimmed, while the text is empty.
     *
     * <p>The placeholder is sanitized with the same rules as the text. The empty string removes the
     * placeholder.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInput message = new TextInput();
     * message.setPlaceholder("Type a message and press Enter");
     * }</pre>
     *
     * @param placeholder the placeholder; must not be {@code null}; empty for none
     * @throws NullPointerException if {@code placeholder} is {@code null}; the message is
     *                              {@code "placeholder"}
     */
    public void setPlaceholder(@NotNull final String placeholder) {
        Objects.requireNonNull(placeholder, "placeholder");
        this.placeholderLine = GraphemeLine.of(GraphemeLine.sanitize(placeholder));
    }

    /**
     * Returns whether this input has the focus.
     *
     * <p>The state follows {@link #onFocusGained()} and {@link #onFocusLost()}, which a
     * {@link FocusRing} calls. A view that uses the input without a ring calls
     * {@code onFocusGained()} itself so that the cursor is shown.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInput input = new TextInput();
     * Cmd none = input.onFocusGained();
     * input.isFocused();   // true
     * }</pre>
     *
     * @return {@code true} between {@link #onFocusGained()} and the next {@link #onFocusLost()}
     */
    @Contract(pure = true)
    public boolean isFocused() {
        return this.focused;
    }

    /**
     * Registers the listener called when a key or paste changes the text.
     *
     * <p>The listener receives the text after the change and returns the command the change causes,
     * which becomes the result of the handler; {@link Cmd#none()} for nothing. It replaces any
     * listener registered before. It is not called for cursor movement, for a key that changes
     * nothing, or for {@link #setText(String)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInput filter = new TextInput()
     *         .onChange(text -> {
     *             visible = packages.stream().filter(name -> name.contains(text)).toList();
     *             return Cmd.none();
     *         });
     * }</pre>
     *
     * @param listener receives the new text and returns a command; must not be {@code null}, must not
     *                 return {@code null}
     * @return this input, for chaining
     * @throws NullPointerException if {@code listener} is {@code null}; the message is
     *                              {@code "listener"}
     */
    @Contract("_ -> this")
    @NotNull
    public TextInput onChange(@NotNull final Function<? super String, ? extends Cmd> listener) {
        this.changeListener = Objects.requireNonNull(listener, "listener");
        return this;
    }

    /**
     * Registers the listener called when Enter is pressed.
     *
     * <p>The listener receives the current text and returns the command the submission causes,
     * which becomes the result of the handler. It replaces any listener registered before. While no
     * submit listener is registered, Enter is ignored and reaches the view.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInput command = new TextInput();
     * command.onSubmit(text -> {
     *     history.add(text);
     *     command.setText("");
     *     return Cmd.run(() -> shell.execute(text), Output::new, Failed::new);
     * });
     * }</pre>
     *
     * @param listener receives the text and returns a command; must not be {@code null}, must not
     *                 return {@code null}
     * @return this input, for chaining
     * @throws NullPointerException if {@code listener} is {@code null}; the message is
     *                              {@code "listener"}
     */
    @Contract("_ -> this")
    @NotNull
    public TextInput onSubmit(@NotNull final Function<? super String, ? extends Cmd> listener) {
        this.submitListener = Objects.requireNonNull(listener, "listener");
        return this;
    }

    /**
     * Edits the text or moves the cursor for a key, following the key table in the class
     * documentation.
     *
     * <p>The method does not depend on {@link #isFocused()}: a view may call it directly. Tab and
     * Shift+Tab are always ignored, so a {@link FocusRing} uses them for traversal.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInput input = new TextInput();
     * input.handleKey(new KeyEvent.CharKey('h', Modifiers.NONE));   // consumed, text "h"
     * input.handleKey(new KeyEvent.CharKey('i', Modifiers.NONE));   // consumed, text "hi"
     * input.handleKey(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.NONE));   // ignored
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>If a listener returns {@code null} or throws, the edit that caused the call is already
     * applied to {@link #text()} and {@link #cursor()}.</p>
     *
     * @param key the key; must not be {@code null}
     * @return {@link DispatchResult#consumed()} for a handled key, a {@link DispatchResult.Consumed}
     *         carrying the listener's command if a listener was called, or
     *         {@link DispatchResult#ignored()}; never {@code null}
     * @throws NullPointerException if {@code key} is {@code null} (message {@code "key"}), or a
     *                              listener returns {@code null} (message
     *                              {@code "onChange listener returned null"} or
     *                              {@code "onSubmit listener returned null"})
     */
    @Override
    @NotNull
    public DispatchResult handleKey(@NotNull final KeyEvent key) {
        Objects.requireNonNull(key, "key");
        return switch (key) {
            case KeyEvent.CharKey(int codePoint, Modifiers modifiers) -> handleCharacter(codePoint, modifiers);
            case KeyEvent.SpecialKey(KeyEvent.SpecialKeyType type, Modifiers modifiers) ->
                    handleSpecial(type, modifiers);
            case KeyEvent.FunctionKey ignoredFunctionKey -> DispatchResult.ignored();
        };
    }

    /**
     * Inserts pasted text at the cursor as one edit.
     *
     * <p>The text is sanitized first (see the class documentation), then inserted, and the cursor is
     * placed after it. The paste is always consumed, also when it is empty or consists only of
     * removed control characters; such a paste changes nothing and calls no listener.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInput input = new TextInput();
     * input.handlePaste(new PasteEvent("first line\r\nsecond line"));
     * input.text();   // "first line second line"
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>If the change listener returns {@code null} or throws, the paste is already applied.</p>
     *
     * @param paste the paste; must not be {@code null}
     * @return {@link DispatchResult#consumed()}, or a {@link DispatchResult.Consumed} carrying the
     *         change listener's command if the text changed and a listener is registered; never
     *         {@code null}
     * @throws NullPointerException if {@code paste} is {@code null} (message {@code "paste"}), or the
     *                              change listener returns {@code null} (message
     *                              {@code "onChange listener returned null"})
     */
    @Override
    @NotNull
    public DispatchResult handlePaste(@NotNull final PasteEvent paste) {
        Objects.requireNonNull(paste, "paste");
        return replace(this.cursorCluster, this.cursorCluster, GraphemeLine.sanitize(paste.text()));
    }

    /**
     * Records that this input has received the focus.
     *
     * <p>From now on {@link #render(ScreenBuffer, Region, Theme)} places the terminal cursor. Calling
     * it again changes nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextInput input = new TextInput();
     * Cmd none = input.onFocusGained();   // without a FocusRing, the view calls it itself
     * }</pre>
     *
     * @return {@link Cmd#none()}; never {@code null}
     */
    @Override
    @NotNull
    public Cmd onFocusGained() {
        this.focused = true;
        return Cmd.none();
    }

    /**
     * Records that this input is losing the focus.
     *
     * <p>From now on {@link #render(ScreenBuffer, Region, Theme)} does not place the terminal cursor.
     * Calling it again changes nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd none = input.onFocusLost();
     * input.isFocused();   // false
     * }</pre>
     *
     * @return {@link Cmd#none()}; never {@code null}
     */
    @Override
    @NotNull
    public Cmd onFocusLost() {
        this.focused = false;
        return Cmd.none();
    }

    /**
     * Draws the input into a region of a screen buffer.
     *
     * <ol>
     *   <li>An empty region draws nothing and leaves the buffer's cursor and the visible window
     *       unchanged.</li>
     *   <li>Every cell of the region is filled with a space in {@code theme.baseStyle()}.</li>
     *   <li>The visible window is moved, if needed, so that the cursor lies inside the region (see
     *       "Scrolling" in the class documentation).</li>
     *   <li>The first row of the region shows the visible part of the text in the base style, or,
     *       while the text is empty, the placeholder in the base style with dim set. Nothing is drawn
     *       outside the region; a wide character that does not fit completely is left out.</li>
     *   <li>If the input {@linkplain #isFocused() is focused} and the cursor cell lies inside the
     *       buffer, the buffer's cursor is set to it. Otherwise the buffer's cursor is left as it is;
     *       it is never hidden, so a cursor another component placed survives.</li>
     * </ol>
     * <p>The region may extend beyond the buffer; the part outside is clipped. No listener is called
     * and the text is not changed. Rendering the same state twice produces the same cells.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public void render(ScreenBuffer screen) {
     *     Theme theme = AetherContext.current().theme();
     *     screen.putString(0, 2, "Name:", theme.baseStyle());
     *     name.render(screen, new Region(6, 2, Math.max(0, screen.width() - 6), 1), theme);
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Updates only the visible window, which is presentation state; {@link #text()} and
     * {@link #cursor()} are unchanged.</p>
     *
     * <h4>Performance Notes</h4>
     * <p>One binary search per drawn column; allocates one string per drawn character.</p>
     *
     * @param screen the buffer to draw into; must not be {@code null}
     * @param region the cells the input occupies; the text uses its first row; must not be
     *               {@code null}
     * @param theme  the theme whose base style the input is drawn with; must not be {@code null}
     * @throws NullPointerException if {@code screen}, {@code region} or {@code theme} is {@code null},
     *                              checked in that order; the message names the parameter
     */
    public void render(@NotNull final ScreenBuffer screen, @NotNull final Region region,
                       @NotNull final Theme theme) {
        Objects.requireNonNull(screen, "screen");
        Objects.requireNonNull(region, "region");
        Objects.requireNonNull(theme, "theme");
        if (region.isEmpty()) {
            return;
        }
        final Style base = theme.baseStyle();
        screen.fill(region.x(), region.y(), region.width(), region.height(), new Cell(" ", base));
        final GraphemeLine text = this.line;
        final int width = region.width();
        final int cursorColumn = text.column(this.cursorCluster);
        final int total = text.totalWidth();
        // The last column of the region is kept for the cursor, hence width - 1 wherever the window
        // must contain the cursor column itself.
        int scroll = text.column(text.ceilColumn(this.scrollColumn));
        if (cursorColumn < scroll) {
            scroll = cursorColumn;
        }
        if (cursorColumn - scroll > width - 1) {
            scroll = text.column(text.ceilColumn(cursorColumn - (width - 1)));
        }
        scroll = Math.min(scroll, text.column(text.ceilColumn(Math.max(0, total - (width - 1)))));
        this.scrollColumn = scroll;
        if (text.clusterCount() == 0 && this.placeholderLine.clusterCount() > 0) {
            drawLine(screen, region, this.placeholderLine, 0, base.withDim(true));
        } else {
            drawLine(screen, region, text, scroll, base);
        }
        if (this.focused) {
            final int cursorX = region.x() + (cursorColumn - scroll);
            if (cursorX < screen.width() && region.y() < screen.height()) {
                screen.setCursor(new Position(cursorX, region.y()));
            }
        }
    }

    /**
     * Draws the part of a line that starts at a display column into the first row of a region.
     *
     * <p>The clusters are drawn one by one rather than with one {@code putString} of a substring,
     * because {@code putString} clips only at the buffer edge: drawing per cluster lets a wide
     * character that would cross the right edge of the region be left out instead of spilling into
     * the neighboring cell. Zero-width clusters are skipped, as the buffer skips them too. Each drawn
     * column costs one binary search, so the work depends on the width of the region, not on the
     * length of the text.</p>
     *
     * @param screen the buffer to draw into; must not be {@code null}
     * @param region the non-empty region to draw into; must not be {@code null}
     * @param shown  the line to draw; must not be {@code null}
     * @param from   the display column of the line shown at the left edge of the region; a cluster
     *               start column of {@code shown}
     * @param style  the style of every drawn cell; must not be {@code null}
     */
    private static void drawLine(@NotNull final ScreenBuffer screen, @NotNull final Region region,
                                 @NotNull final GraphemeLine shown, final int from, @NotNull final Style style) {
        final int width = region.width();
        int column = from;
        while (column - from < width && column < shown.totalWidth()) {
            // The cluster drawn at this column is the last one starting at or before it; zero-width
            // clusters before it share its column and are jumped over by the search, so a long run
            // of them costs no more than one character.
            final int cluster = shown.ceilColumn(column + 1) - 1;
            final int clusterWidth = shown.column(cluster + 1) - shown.column(cluster);
            if (column - from + clusterWidth > width) {
                return;
            }
            screen.putString(region.x() + (column - from), region.y(), shown.cluster(cluster), style);
            column += clusterWidth;
        }
    }

    /**
     * Handles a {@link KeyEvent.CharKey}: typing, and the Ctrl letters of the key table.
     *
     * <p>Split from {@link #handleKey(KeyEvent)} so the exhaustive switch over the key kinds stays
     * readable. Shift is accepted for typing because it does not change what a printable character
     * means; Alt, Ctrl and Meta combinations are shortcuts and are left to the view. The code point is
     * sanitized like any other inserted text before it is applied: {@link KeyEvent.CharKey} allows
     * U+2028 LINE SEPARATOR and U+2029 PARAGRAPH SEPARATOR, which a single-line field must not hold, so
     * {@link GraphemeLine#sanitize(CharSequence)} turns either into a space.</p>
     *
     * @param codePoint the printable code point of the key
     * @param modifiers the modifiers held; must not be {@code null}
     * @return the result of the key; never {@code null}
     * @throws NullPointerException if the change listener returns {@code null}
     */
    @NotNull
    private DispatchResult handleCharacter(final int codePoint, @NotNull final Modifiers modifiers) {
        if (!modifiers.alt() && !modifiers.control() && !modifiers.meta()) {
            return replace(this.cursorCluster, this.cursorCluster,
                    GraphemeLine.sanitize(Character.toString(codePoint)));
        }
        if (!modifiers.equals(Modifiers.CONTROL)) {
            return DispatchResult.ignored();
        }
        return switch (codePoint) {
            case 'a' -> moveTo(0);
            case 'e' -> moveTo(this.line.clusterCount());
            case 'w' -> replace(previousWordStart(), this.cursorCluster, "");
            case 'u' -> replace(0, this.cursorCluster, "");
            case 'k' -> replace(this.cursorCluster, this.line.clusterCount(), "");
            default -> DispatchResult.ignored();
        };
    }

    /**
     * Handles a {@link KeyEvent.SpecialKey} following the key table.
     *
     * <p>Lists every {@link KeyEvent.SpecialKeyType} constant, so a new constant is a compile error
     * here rather than silently ignored.</p>
     *
     * @param type      the special key; must not be {@code null}
     * @param modifiers the modifiers held; must not be {@code null}
     * @return the result of the key; never {@code null}
     * @throws NullPointerException if a listener returns {@code null}
     */
    @NotNull
    private DispatchResult handleSpecial(@NotNull final KeyEvent.SpecialKeyType type,
                                         @NotNull final Modifiers modifiers) {
        final boolean none = modifiers.equals(Modifiers.NONE);
        final boolean word = modifiers.equals(Modifiers.CONTROL) || modifiers.equals(Modifiers.ALT);
        return switch (type) {
            case ENTER -> none ? submit() : DispatchResult.ignored();
            case BACKSPACE -> {
                if (none || modifiers.equals(Modifiers.CONTROL)) {
                    yield this.cursorCluster == 0
                            ? DispatchResult.consumed()
                            : replace(this.cursorCluster - 1, this.cursorCluster, "");
                }
                yield modifiers.equals(Modifiers.ALT)
                        ? replace(previousWordStart(), this.cursorCluster, "")
                        : DispatchResult.ignored();
            }
            case DELETE -> {
                if (!none) {
                    yield DispatchResult.ignored();
                }
                yield this.cursorCluster == this.line.clusterCount()
                        ? DispatchResult.consumed()
                        : replace(this.cursorCluster, this.cursorCluster + 1, "");
            }
            case LEFT -> none ? moveTo(Math.max(0, this.cursorCluster - 1))
                    : word ? moveTo(previousWordStart()) : DispatchResult.ignored();
            case RIGHT -> none ? moveTo(Math.min(this.line.clusterCount(), this.cursorCluster + 1))
                    : word ? moveTo(nextWordEnd()) : DispatchResult.ignored();
            case HOME -> none ? moveTo(0) : DispatchResult.ignored();
            case END -> none ? moveTo(this.line.clusterCount()) : DispatchResult.ignored();
            case TAB, ESCAPE, UP, DOWN, PAGE_UP, PAGE_DOWN, INSERT -> DispatchResult.ignored();
        };
    }

    /**
     * Calls the submit listener with the current text.
     *
     * <p>The listener is read into a local before the call and nothing is touched afterwards, so a
     * listener that changes this input - or registers another listener - sees a consistent state.</p>
     *
     * @return the listener's command as a consumed result, or {@link DispatchResult#ignored()} if no
     *         submit listener is registered; never {@code null}
     * @throws NullPointerException if the listener returns {@code null}
     */
    @NotNull
    private DispatchResult submit() {
        final Function<? super String, ? extends Cmd> listener = this.submitListener;
        if (listener == null) {
            return DispatchResult.ignored();
        }
        return DispatchResult.consumed(
                Objects.requireNonNull(listener.apply(this.line.text()), "onSubmit listener returned null"));
    }

    /**
     * Moves the cursor to a cluster position without changing the text.
     *
     * <p>Cursor movement never calls a listener, so every movement key shares this one line.</p>
     *
     * @param cluster the new cursor position, in {@code [0, line.clusterCount()]}
     * @return {@link DispatchResult#consumed()}; never {@code null}
     */
    @NotNull
    private DispatchResult moveTo(final int cluster) {
        this.cursorCluster = cluster;
        return DispatchResult.consumed();
    }

    /**
     * Returns the start of the word before the cursor.
     *
     * <p>Steps left over white space, then over the characters that are not white space; so from
     * inside a word it finds that word's start, and from its start the previous word's start.</p>
     *
     * @return the cluster position, in {@code [0, cursorCluster]}
     */
    private int previousWordStart() {
        int cluster = this.cursorCluster;
        while (cluster > 0 && this.line.isWhitespace(cluster - 1)) {
            cluster--;
        }
        while (cluster > 0 && !this.line.isWhitespace(cluster - 1)) {
            cluster--;
        }
        return cluster;
    }

    /**
     * Returns the end of the word after the cursor.
     *
     * <p>Steps right over white space, then over the characters that are not white space; the mirror
     * image of {@link #previousWordStart()}.</p>
     *
     * @return the cluster position, in {@code [cursorCluster, line.clusterCount()]}
     */
    private int nextWordEnd() {
        final int count = this.line.clusterCount();
        int cluster = this.cursorCluster;
        while (cluster < count && this.line.isWhitespace(cluster)) {
            cluster++;
        }
        while (cluster < count && !this.line.isWhitespace(cluster)) {
            cluster++;
        }
        return cluster;
    }

    /**
     * Replaces the clusters {@code [from, to)} with sanitized text; the single path of every edit.
     *
     * <p>The new text is indexed with {@link GraphemeLine#replace(int, int, String)}, which segments
     * the text around the edit again, because an insertion or deletion can move cluster boundaries
     * there - a regional indicator typed before a flag pairs with the flag's first half - and copies
     * the index of the rest, so a key in a long line does not segment the whole line. The cursor is
     * placed by string index, because the boundaries around the edit can move: after an insertion at
     * the first boundary at or after its end, after a deletion at the boundary at or before the
     * deletion point. All fields are assigned before the change listener is called, and nothing is read or
     * written after it returns, so the listener may change this input re-entrantly.</p>
     *
     * @param from      the first cluster to replace, in {@code [0, to]}
     * @param to        the cluster position after the last cluster to replace, in
     *                  {@code [from, line.clusterCount()]}
     * @param insertion the text to insert; must not be {@code null}, already free of control
     *                  characters and unpaired surrogates
     * @return {@link DispatchResult#consumed()}, or the change listener's command as a consumed
     *         result if the text changed and a listener is registered; never {@code null}
     * @throws NullPointerException if the change listener returns {@code null}
     */
    @NotNull
    private DispatchResult replace(final int from, final int to, @NotNull final String insertion) {
        if (from == to && insertion.isEmpty()) {
            return DispatchResult.consumed();
        }
        final GraphemeLine before = this.line;
        final String oldText = before.text();
        final int offset = before.start(from);
        final GraphemeLine after = before.replace(offset, before.start(to), insertion);
        final String newText = after.text();
        this.line = after;
        this.cursorCluster = insertion.isEmpty()
                ? after.floorCluster(offset)
                : after.ceilCluster(offset + insertion.length());
        final Function<? super String, ? extends Cmd> listener = this.changeListener;
        if (listener == null || newText.equals(oldText)) {
            return DispatchResult.consumed();
        }
        return DispatchResult.consumed(
                Objects.requireNonNull(listener.apply(newText), "onChange listener returned null"));
    }
}
