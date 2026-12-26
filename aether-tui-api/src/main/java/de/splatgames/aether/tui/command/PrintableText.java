package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.Objects;

/**
 * Makes text safe to print to a terminal by writing every character that a terminal would act on
 * as a visible escape.
 *
 * <p>Messages of a {@link CommandException} and {@link HelpText#plainText()} are written to standard
 * output and standard error, where they do not pass through the screen buffer. They repeat what the
 * user typed - a command name, an option, a value - and a shell passes on what it expands, such as a
 * file name. A control character in such a token would reach the terminal as a command, so it is
 * replaced by its escape {@code \}{@code uXXXX} (four upper-case hex digits), which shows the user
 * what they typed.</p>
 *
 * <h2>What Is Escaped</h2>
 * <ul>
 *   <li>every code point of type {@link Character#CONTROL}: the C0 controls including {@code ESC},
 *       line breaks and Tab, {@code DEL}, and the C1 controls including the single-byte CSI
 *       U+009B;</li>
 *   <li>U+2028 LINE SEPARATOR and U+2029 PARAGRAPH SEPARATOR;</li>
 *   <li>the characters that change the direction of text: U+061C, U+200E, U+200F, U+202A to U+202E
 *       and U+2066 to U+2069, which can make a message read differently from what it says;</li>
 *   <li>every unpaired surrogate, which has no encoding in UTF-8.</li>
 * </ul>
 * <p>Everything else is kept, including a backslash: the escape is for reading, not for parsing
 * back.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; may be called from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.1
 */
final class PrintableText {

    /**
     * Prevents instantiation; the class only has a static method.
     */
    private PrintableText() {
    }

    /**
     * Returns the text with every character of the list above written as {@code \}{@code uXXXX}.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * String token = "x" + (char) 27 + "[2J";
     * PrintableText.escape(token);     // the six characters backslash, u, 0, 0, 1, B replace ESC
     * PrintableText.escape("plain");   // "plain", the same instance
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Linear in the length of the text; text that needs no escape is returned without a copy.</p>
     *
     * @param text the text; must not be {@code null}
     * @return the escaped text; {@code text} itself if nothing needed an escape; never {@code null}
     * @throws NullPointerException if {@code text} is {@code null}
     */
    @Contract(pure = true)
    @NotNull
    static String escape(@NotNull final String text) {
        Objects.requireNonNull(text, "text");
        StringBuilder out = null;
        int index = 0;
        while (index < text.length()) {
            final int codePoint = text.codePointAt(index);
            final int length = Character.charCount(codePoint);
            final boolean escaped = needsEscape(codePoint);
            if (escaped && out == null) {
                out = new StringBuilder(text.length() + 16);
                out.append(text, 0, index);
            }
            if (out != null) {
                if (escaped) {
                    // Every escaped code point is in the BMP, so four digits are enough.
                    out.append("\\u").append(String.format(Locale.ROOT, "%04X", codePoint));
                } else {
                    out.appendCodePoint(codePoint);
                }
            }
            index += length;
        }
        return out == null ? text : out.toString();
    }

    /**
     * Returns whether a code point is written as an escape.
     *
     * <p>{@link String#codePointAt(int)} returns an unpaired surrogate as itself, so a surrogate seen
     * here is always unpaired.</p>
     *
     * @param codePoint the code point
     * @return {@code true} for the code points listed in the class description
     */
    @Contract(pure = true)
    private static boolean needsEscape(final int codePoint) {
        final int type = Character.getType(codePoint);
        return type == Character.CONTROL
                || type == Character.SURROGATE
                || codePoint == 0x2028 || codePoint == 0x2029
                || codePoint == 0x061C || codePoint == 0x200E || codePoint == 0x200F
                || (codePoint >= 0x202A && codePoint <= 0x202E)
                || (codePoint >= 0x2066 && codePoint <= 0x2069);
    }
}
