package de.splatgames.aether.tui.input;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.util.Objects;

/**
 * A key press: a character, a special key or a function key, together with the modifiers held.
 *
 * <p>{@code KeyEvent} is a closed hierarchy of three records. Every key has exactly one
 * representation, which makes equality-based key bindings unambiguous: Enter, Tab, Backspace and
 * Escape are always {@link SpecialKey}s and never a {@link CharKey} holding a control
 * character.</p>
 *
 * <h2>Key Kinds</h2>
 * <ul>
 *   <li>{@link CharKey} - a printable character, as the terminal produced it. Typed {@code A} is
 *       {@code CharKey('A', NONE)}; Shift is never inferred for printable characters. Ctrl+letter
 *       is always the lowercase letter with {@link Modifiers#CONTROL}.</li>
 *   <li>{@link SpecialKey} - one of the non-printing keys listed in {@link SpecialKeyType}.</li>
 *   <li>{@link FunctionKey} - {@code F1}, {@code F2}, ... by number.</li>
 * </ul>
 *
 * <h2>Control Characters - Quick Reference</h2>
 * <p>In raw mode, the terminal sends several keys as one C0 control byte, and several keys share a
 * byte. {@link InputDecoder} reports them canonically:</p>
 * <ul>
 *   <li>{@code 0x0D} - {@code SpecialKey(ENTER)}; {@code 0x09} - {@code SpecialKey(TAB)};
 *       {@code 0x7F} - {@code SpecialKey(BACKSPACE)};</li>
 *   <li>{@code 0x08} - {@code SpecialKey(BACKSPACE, CONTROL)};</li>
 *   <li>{@code 0x00} - {@code CharKey(' ', CONTROL)};</li>
 *   <li>{@code 0x01..0x1A} otherwise - {@code CharKey('a'..'z', CONTROL)}, so {@code 0x0A} is
 *       Ctrl+J and {@code 0x03} is Ctrl+C;</li>
 *   <li>{@code 0x1C..0x1F} - {@code CharKey} of {@code \}, {@code ]}, {@code ^} and {@code _}
 *       with {@code CONTROL}.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>All implementations are immutable records; freely shareable between threads.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * static final KeyEvent SAVE = new KeyEvent.CharKey('s', Modifiers.CONTROL);
 *
 * static String handle(KeyEvent key) {
 *     if (key.equals(SAVE)) {
 *         return "save";
 *     }
 *     return switch (key) {
 *         case KeyEvent.CharKey(int codePoint, Modifiers modifiers) when modifiers.isNone() ->
 *                 "insert " + Character.toString(codePoint);
 *         case KeyEvent.CharKey other -> "unbound " + other;
 *         case KeyEvent.SpecialKey(KeyEvent.SpecialKeyType type, Modifiers modifiers) -> switch (type) {
 *             case ENTER -> "submit";
 *             case ESCAPE -> "cancel";
 *             default -> "move " + type;
 *         };
 *         case KeyEvent.FunctionKey(int number, Modifiers modifiers) -> "help page " + number;
 *     };
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see InputDecoder
 * @see Modifiers
 * @since 0.1.0
 */
public sealed interface KeyEvent extends InputEvent
        permits KeyEvent.CharKey, KeyEvent.SpecialKey, KeyEvent.FunctionKey {

    /**
     * Returns the modifiers held while the key was pressed.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * KeyEvent key = new KeyEvent.FunctionKey(5, Modifiers.SHIFT);
     * boolean shifted = key.modifiers().shift(); // true
     * }</pre>
     *
     * @return the modifiers; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    Modifiers modifiers();

    /**
     * A printable character.
     *
     * <p>The code point is a Unicode scalar value that is not a control character: C0 controls
     * ({@code U+0000..U+001F}), DEL ({@code U+007F}), C1 controls ({@code U+0080..U+009F}),
     * surrogates ({@code U+D800..U+DFFF}) and values outside {@code 0..U+10FFFF} are rejected.
     * The replacement character {@code U+FFFD}, which stands for malformed input, and
     * noncharacters such as {@code U+FFFF} are allowed.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * KeyEvent.CharKey umlaut = new KeyEvent.CharKey(0xE4, Modifiers.ALT); // Alt+ä
     * KeyEvent.CharKey interrupt = new KeyEvent.CharKey('c', Modifiers.CONTROL);
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @param codePoint the character's code point; a printable Unicode scalar value
     * @param modifiers the modifiers held; must not be {@code null}
     * @author Erik Pförtner
     */
    record CharKey(@Range(from = 0x20, to = 0x10FFFF) int codePoint, @NotNull Modifiers modifiers)
            implements KeyEvent {

        /**
         * Validates the code point and the modifiers.
         *
         * <p>The modifiers are checked first, so a {@code null} modifiers argument raises
         * {@link NullPointerException} even when the code point is invalid as well.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * KeyEvent.CharKey euro = new KeyEvent.CharKey(0x20AC, Modifiers.NONE);
         * // new KeyEvent.CharKey(0x1B, Modifiers.NONE) throws IllegalArgumentException
         * }</pre>
         *
         * @param codePoint the character's code point; a printable Unicode scalar value
         * @param modifiers the modifiers held; must not be {@code null}
         * @throws NullPointerException     if {@code modifiers} is {@code null}
         * @throws IllegalArgumentException if {@code codePoint} is below {@code 0x20}, equal to
         *                                  {@code 0x7F}, in {@code 0x80..0x9F}, in
         *                                  {@code 0xD800..0xDFFF}, negative or above
         *                                  {@code 0x10FFFF}; the message names the value in
         *                                  hexadecimal
         */
        public CharKey {
            Objects.requireNonNull(modifiers, "modifiers");
            if (codePoint < 0x20
                    || codePoint == 0x7F
                    || (codePoint >= 0x80 && codePoint <= 0x9F)
                    || (codePoint >= 0xD800 && codePoint <= 0xDFFF)
                    || codePoint > 0x10FFFF) {
                throw new IllegalArgumentException(
                        "codePoint is not a printable scalar value: " + String.format("U+%04X", codePoint));
            }
        }
    }

    /**
     * A non-printing key such as Enter, an arrow key or Delete.
     *
     * <h2>Example</h2>
     * <pre>{@code
     * KeyEvent.SpecialKey backTab = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.SHIFT);
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @param type      which key; must not be {@code null}
     * @param modifiers the modifiers held; must not be {@code null}
     * @author Erik Pförtner
     */
    record SpecialKey(@NotNull SpecialKeyType type, @NotNull Modifiers modifiers) implements KeyEvent {

        /**
         * Validates the components.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * KeyEvent.SpecialKey shiftDelete = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.DELETE, Modifiers.SHIFT);
         * }</pre>
         *
         * @param type      which key; must not be {@code null}
         * @param modifiers the modifiers held; must not be {@code null}
         * @throws NullPointerException if {@code type} or {@code modifiers} is {@code null}; the
         *                              message names the component
         */
        public SpecialKey {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(modifiers, "modifiers");
        }
    }

    /**
     * A function key, identified by its number: {@code 1} for F1, {@code 12} for F12.
     *
     * <p>{@link InputDecoder} produces the numbers {@code 1..20}. No upper bound is enforced.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * KeyEvent.FunctionKey ctrlF3 = new KeyEvent.FunctionKey(3, Modifiers.CONTROL);
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @param number    the function key number; at least {@code 1}
     * @param modifiers the modifiers held; must not be {@code null}
     * @author Erik Pförtner
     */
    record FunctionKey(@Range(from = 1, to = Integer.MAX_VALUE) int number, @NotNull Modifiers modifiers)
            implements KeyEvent {

        /**
         * Validates the number and the modifiers.
         *
         * <p>The number is checked first, so an invalid number raises
         * {@link IllegalArgumentException} even when the modifiers are {@code null} as well.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * KeyEvent.FunctionKey f12 = new KeyEvent.FunctionKey(12, Modifiers.NONE);
         * // new KeyEvent.FunctionKey(0, Modifiers.NONE) throws IllegalArgumentException
         * }</pre>
         *
         * @param number    the function key number; at least {@code 1}
         * @param modifiers the modifiers held; must not be {@code null}
         * @throws IllegalArgumentException if {@code number} is below {@code 1}
         * @throws NullPointerException     if {@code modifiers} is {@code null}
         */
        public FunctionKey {
            if (number < 1) {
                throw new IllegalArgumentException("number must be at least 1: " + number);
            }
            Objects.requireNonNull(modifiers, "modifiers");
        }
    }

    /**
     * The non-printing keys a {@link SpecialKey} can represent.
     *
     * <h2>Example</h2>
     * <pre>{@code
     * boolean vertical = switch (type) {
     *     case UP, DOWN, PAGE_UP, PAGE_DOWN -> true;
     *     default -> false;
     * };
     * }</pre>
     *
     * @author Erik Pförtner
     */
    enum SpecialKeyType {
        /** Enter (Return). */
        ENTER,
        /** Tab; Shift+Tab (back-tab) is {@code TAB} with {@link Modifiers#SHIFT}. */
        TAB,
        /** Backspace. */
        BACKSPACE,
        /** Escape. */
        ESCAPE,
        /** Cursor up. */
        UP,
        /** Cursor down. */
        DOWN,
        /** Cursor left. */
        LEFT,
        /** Cursor right. */
        RIGHT,
        /** Home. */
        HOME,
        /** End. */
        END,
        /** Page Up. */
        PAGE_UP,
        /** Page Down. */
        PAGE_DOWN,
        /** Insert. */
        INSERT,
        /** Delete (forward delete). */
        DELETE
    }
}
