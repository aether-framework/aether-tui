package de.splatgames.aether.tui.examples.assistant.ui;

import de.splatgames.aether.tui.render.TextWidth;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Wraps styled text to a width by words.
 *
 * <p>Widths are terminal columns measured with {@link TextWidth}, so wide characters and emoji wrap
 * correctly. Words are broken at white space; a word longer than a whole line is broken between
 * characters. White space at the start and end of a wrapped line is dropped. Every line after the
 * first gets its own prefix, which gives bullets and tool output a hanging indent.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; safe to call from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class TextWrap {

    /**
     * Prevents instantiation: this class only holds static wrapping logic.
     */
    private TextWrap() {
    }

    /**
     * Wraps spans into lines of at most a width, including the prefixes.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * List<Line> lines = TextWrap.wrap(List.of(new Span("one two three", style)), 9,
     *         List.of(new Span("- ", style)), List.of(new Span("  ", style)));
     * // "- one two", "  three"
     * }</pre>
     *
     * @param content     the text to wrap; must not be {@code null}
     * @param width       the width of every line including its prefix; at least the prefix width
     *                    plus one is needed for text to fit, and less still yields one character per line
     * @param firstPrefix the spans before the first line; must not be {@code null}
     * @param nextPrefix  the spans before every further line; must not be {@code null}
     * @return the wrapped lines; at least one line; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public static List<Line> wrap(@NotNull final List<Span> content, final int width,
                                  @NotNull final List<Span> firstPrefix, @NotNull final List<Span> nextPrefix) {
        Objects.requireNonNull(content, "content");
        final List<Line> lines = new ArrayList<>();
        List<Span> current = new ArrayList<>();
        int column = 0;
        int available = Math.max(1, width - new Line(firstPrefix).width());
        final int nextAvailable = Math.max(1, width - new Line(nextPrefix).width());
        boolean first = true;
        for (final Span token : tokens(content)) {
            final int tokenWidth = token.width();
            final boolean blank = token.text().isBlank();
            if (blank) {
                if (column > 0 && column + tokenWidth <= available) {
                    current.add(token);
                    column += tokenWidth;
                }
                continue;
            }
            if (column + tokenWidth > available && column > 0) {
                lines.add(finishLine(current, first ? firstPrefix : nextPrefix));
                first = false;
                available = nextAvailable;
                current = new ArrayList<>();
                column = 0;
            }
            if (tokenWidth <= available) {
                current.add(token);
                column += tokenWidth;
                continue;
            }
            for (final Span piece : breakWord(token, available)) {
                if (column > 0) {
                    lines.add(finishLine(current, first ? firstPrefix : nextPrefix));
                    first = false;
                    available = nextAvailable;
                    current = new ArrayList<>();
                    column = 0;
                }
                current.add(piece);
                column += piece.width();
            }
        }
        lines.add(finishLine(current, first ? firstPrefix : nextPrefix));
        return List.copyOf(lines);
    }

    /**
     * Splits spans into alternating runs of white space and of other characters, keeping styles.
     *
     * @param content the spans; must not be {@code null}
     * @return the tokens in order; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static List<Span> tokens(@NotNull final List<Span> content) {
        final List<Span> tokens = new ArrayList<>();
        for (final Span span : content) {
            final String text = span.text();
            int start = 0;
            while (start < text.length()) {
                final boolean space = Character.isWhitespace(text.charAt(start));
                int end = start;
                while (end < text.length() && Character.isWhitespace(text.charAt(end)) == space) {
                    end++;
                }
                tokens.add(new Span(text.substring(start, end), span.style()));
                start = end;
            }
        }
        return tokens;
    }

    /**
     * Breaks a word that is wider than a line into pieces that fit.
     *
     * @param word  the word; must not be {@code null}
     * @param width the width of a line; positive
     * @return the pieces in order; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static List<Span> breakWord(@NotNull final Span word, final int width) {
        final List<Span> pieces = new ArrayList<>();
        final String text = word.text();
        int start = 0;
        int column = 0;
        int index = 0;
        while (index < text.length()) {
            final int codePoint = text.codePointAt(index);
            final int charWidth = TextWidth.ofCodePoint(codePoint);
            if (column + charWidth > width && index > start) {
                pieces.add(new Span(text.substring(start, index), word.style()));
                start = index;
                column = 0;
            }
            column += charWidth;
            index += Character.charCount(codePoint);
        }
        pieces.add(new Span(text.substring(start), word.style()));
        return pieces;
    }

    /**
     * Drops trailing white space and puts the prefix in front.
     *
     * @param spans  the spans of the line; must not be {@code null}
     * @param prefix the prefix; must not be {@code null}
     * @return the finished line; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static Line finishLine(@NotNull final List<Span> spans, @NotNull final List<Span> prefix) {
        final List<Span> trimmed = new ArrayList<>(spans);
        while (!trimmed.isEmpty() && trimmed.getLast().text().isBlank()) {
            trimmed.removeLast();
        }
        return new Line(trimmed).prefixed(prefix);
    }
}
