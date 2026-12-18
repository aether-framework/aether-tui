package de.splatgames.aether.tui.examples.assistant.ui;

import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.TextWidth;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * One row of styled text.
 *
 * <p>Everything the assistant draws below the transcript's layout step is a list of lines: wrapping
 * produces them, and {@link #draw(ScreenBuffer, int, int, int)} puts one on the screen clipped to a
 * width, so no row ever spills into a neighboring area.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>An immutable value; the spans are an unmodifiable copy.</p>
 *
 * @param spans the runs of text from left to right; never {@code null}
 * @author Erik Pförtner
 * @since 0.1.0
 */
public record Line(@NotNull @Unmodifiable List<Span> spans) {

    /** A line without text. */
    @NotNull
    public static final Line EMPTY = new Line(List.of());

    /**
     * Creates a line and copies the spans.
     *
     * @param spans the runs of text
     * @throws NullPointerException if {@code spans} or a span is {@code null}
     */
    public Line {
        spans = List.copyOf(spans);
    }

    /**
     * Returns a line of one span.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Line.of("ready", theme.baseStyle().withBold(true));
     * }</pre>
     *
     * @param text  the text; must not be {@code null}
     * @param style the style; must not be {@code null}
     * @return a new line; never {@code null}
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    public static Line of(@NotNull final String text, @NotNull final Style style) {
        return new Line(List.of(new Span(text, style)));
    }

    /**
     * Returns this line followed by more spans.
     *
     * @param more the spans to append; must not be {@code null}
     * @return a new line; never {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Line plus(@NotNull final Span... more) {
        final List<Span> joined = new ArrayList<>(this.spans);
        joined.addAll(List.of(more));
        return new Line(joined);
    }

    /**
     * Returns this line after a prefix.
     *
     * @param prefix the spans to put first; must not be {@code null}
     * @return a new line; never {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Line prefixed(@NotNull final List<Span> prefix) {
        final List<Span> joined = new ArrayList<>(prefix);
        joined.addAll(this.spans);
        return new Line(joined);
    }

    /**
     * Returns the number of terminal columns the line occupies.
     *
     * @return the display width; zero for an empty line
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int width() {
        int total = 0;
        for (final Span span : this.spans) {
            total += span.width();
        }
        return total;
    }

    /**
     * Returns the plain text of the line.
     *
     * @return the concatenated span texts; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public String text() {
        final StringBuilder text = new StringBuilder();
        for (final Span span : this.spans) {
            text.append(span.text());
        }
        return text.toString();
    }

    /**
     * Draws the line, cutting it off at a width.
     *
     * <p>A character that would cross the limit is not drawn, so a wide character at the edge leaves
     * its column empty rather than overflowing.</p>
     *
     * @param screen   the buffer; must not be {@code null}
     * @param x        the first column
     * @param y        the row
     * @param maxWidth the most columns drawn; zero or negative draws nothing
     * @return the column after the last drawn character
     */
    public int draw(@NotNull final ScreenBuffer screen, final int x, final int y, final int maxWidth) {
        Objects.requireNonNull(screen, "screen");
        int column = x;
        final int limit = x + Math.max(0, maxWidth);
        for (final Span span : this.spans) {
            final String text = span.text();
            int start = 0;
            int width = 0;
            int end = 0;
            while (end < text.length()) {
                final int codePoint = text.codePointAt(end);
                final int next = end + Character.charCount(codePoint);
                final int charWidth = TextWidth.ofCodePoint(codePoint);
                if (column + width + charWidth > limit) {
                    screen.putString(column, y, text.substring(start, end), span.style());
                    return column + width;
                }
                width += charWidth;
                end = next;
            }
            column = screen.putString(column, y, text.substring(start), span.style());
        }
        return column;
    }
}
