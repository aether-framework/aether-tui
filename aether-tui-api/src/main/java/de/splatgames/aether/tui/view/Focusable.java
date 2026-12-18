package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.PasteEvent;
import org.jetbrains.annotations.NotNull;

/**
 * A component inside a view that can hold the keyboard focus: a text field, a list, a button.
 *
 * <p>A focusable component is a member of its view's {@link FocusRing}. The ring hands key and
 * paste input to the focused member only and tells members when they gain or lose focus. What a
 * component does with focus - highlight itself, show the text cursor - is its own business; it
 * reads its focus state in its render code.</p>
 *
 * <h2>Callbacks</h2>
 * <ul>
 *   <li>{@link #handleKey(KeyEvent)} - a key while focused; answer {@link DispatchResult#ignored()}
 *       to let the ring use Tab and Shift+Tab for traversal;</li>
 *   <li>{@link #handlePaste(PasteEvent)} - pasted text while focused; ignored by default;</li>
 *   <li>{@link #onFocusGained()}, {@link #onFocusLost()} - focus changes; nothing by default.</li>
 * </ul>
 * <p>Every callback returns a non-null result; the ring reports {@code null} as a
 * {@link NullPointerException} naming the callback, for example
 * {@code "handleKey returned null"}. {@code onFocusGained} and {@code onFocusLost} must not change
 * the ring that calls them; the ring throws {@link IllegalStateException} if they try.
 * {@code handleKey} and {@code handlePaste} may change the ring, for example to move focus.</p>
 *
 * <h2>Identity</h2>
 * <p>Ring membership is by identity, not by {@code equals}: two equal components are two members.
 * This holds for records implementing {@code Focusable} too.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Called only by a {@link FocusRing}, and therefore only on the thread that uses the ring - in
 * an application the event loop thread.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * final class NameField implements Focusable {
 *     private final StringBuilder text = new StringBuilder();
 *     private boolean focused;
 *
 *     @Override
 *     public DispatchResult handleKey(KeyEvent key) {
 *         return switch (key) {
 *             case KeyEvent.CharKey(int codePoint, Modifiers modifiers) when modifiers.isNone() -> {
 *                 text.appendCodePoint(codePoint);
 *                 yield DispatchResult.consumed();
 *             }
 *             case KeyEvent.SpecialKey(KeyEvent.SpecialKeyType type, Modifiers modifiers)
 *                     when type == KeyEvent.SpecialKeyType.BACKSPACE && !text.isEmpty() -> {
 *                 text.setLength(text.length() - 1);
 *                 yield DispatchResult.consumed();
 *             }
 *             default -> DispatchResult.ignored();
 *         };
 *     }
 *
 *     @Override
 *     public DispatchResult handlePaste(PasteEvent paste) {
 *         text.append(paste.text());
 *         return DispatchResult.consumed();
 *     }
 *
 *     @Override
 *     public Cmd onFocusGained() {
 *         focused = true;
 *         return Cmd.none();
 *     }
 *
 *     @Override
 *     public Cmd onFocusLost() {
 *         focused = false;
 *         return Cmd.none();
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see FocusRing
 * @since 0.1.0
 */
public interface Focusable {

    /**
     * Handles a key while this component has focus.
     *
     * <p>Returning {@link DispatchResult#ignored()} lets the ring treat Tab and Shift+Tab as focus
     * traversal and lets any other key go unhandled. A component that needs Tab itself - for
     * completion, say - consumes it, and traversal does not happen.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public DispatchResult handleKey(KeyEvent key) {
     *     if (key.equals(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ENTER, Modifiers.NONE))) {
     *         return DispatchResult.consumed(Cmd.run(() -> search(text), Found::new, SearchFailed::new));
     *     }
     *     return DispatchResult.ignored();
     * }
     * }</pre>
     *
     * @param key the key event; never {@code null}
     * @return whether the key was handled and the command it caused; must not be {@code null}
     */
    @NotNull
    DispatchResult handleKey(@NotNull final KeyEvent key);

    /**
     * Handles pasted text while this component has focus.
     *
     * <p>The default ignores the paste.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public DispatchResult handlePaste(PasteEvent paste) {
     *     text.append(paste.text().replace('\n', ' '));
     *     return DispatchResult.consumed();
     * }
     * }</pre>
     *
     * @param paste the paste event; never {@code null}
     * @return whether the paste was handled and the command it caused; must not be {@code null}
     */
    @NotNull
    default DispatchResult handlePaste(@NotNull final PasteEvent paste) {
        return DispatchResult.ignored();
    }

    /**
     * Called when this component has become the focused member of its ring.
     *
     * <p>During the call the ring already reports this component as
     * {@linkplain FocusRing#focused() focused}. The default does nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onFocusGained() {
     *     focused = true;
     *     return Cmd.every(Duration.ofMillis(500), Blink::new);   // start the cursor blink
     * }
     * }</pre>
     *
     * @return the command the focus change causes; must not be {@code null}
     */
    @NotNull
    default Cmd onFocusGained() {
        return Cmd.none();
    }

    /**
     * Called when this component is about to lose focus.
     *
     * <p>During the call the ring still reports this component as
     * {@linkplain FocusRing#focused() focused}. The default does nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onFocusLost() {
     *     focused = false;
     *     return Cmd.none();
     * }
     * }</pre>
     *
     * @return the command the focus change causes; must not be {@code null}
     */
    @NotNull
    default Cmd onFocusLost() {
        return Cmd.none();
    }
}
