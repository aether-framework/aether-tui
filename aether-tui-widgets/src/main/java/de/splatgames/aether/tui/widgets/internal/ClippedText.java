package de.splatgames.aether.tui.widgets.internal;

import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.VisibleForTesting;

import java.util.Objects;

/**
 * Draws one line of text into a screen buffer, cut at a column budget without ever splitting a
 * wide character.
 *
 * <p>{@link ScreenBuffer#putString(int, int, String, Style)} clips only at the edge of the buffer,
 * not at the edge of the region a widget owns, and draws a control character as a replacement
 * character whose width disagrees with the text. Every widget that shows a label, a title or a
 * table cell in a fixed number of columns therefore needs the same two steps: sanitize the text
 * into a single line, then draw the longest prefix of whole user-perceived characters that fits.
 * This class keeps that rule in one place.</p>
 *
 * <h2>The Cut Rule</h2>
 * <ul>
 *   <li>The text is sanitized with {@link GraphemeLine#sanitize(CharSequence)}: line breaks and Tab
 *       become spaces, other control characters are removed, unpaired surrogates become U+FFFD.</li>
 *   <li>The drawn prefix consists of whole grapheme clusters and covers at most the budget; a
 *       cluster that would cross the budget, and everything after it, is left out, even if a later
 *       zero-width cluster would still fit.</li>
 *   <li>Cells that the prefix does not cover are not touched; the caller fills its region
 *       first.</li>
 *   <li>Only the first {@link #readLimit(int)} characters of the text are read: {@code 64} per
 *       column of the budget, plus {@code 64}. That is room for every column to hold a cluster as
 *       long as a cell keeps it, so for ordinary text the limit changes nothing. Text with a long
 *       run of zero-width characters or an over-long cluster before the cut is cut at the limit,
 *       and a cluster cut there is left out unless it already has {@code MAX_SYMBOL_CODE_POINTS}
 *       code points, all a cell keeps of it; what is drawn is then a prefix of what the whole text
 *       would draw.</li>
 * </ul>
 *
 * <h2>Performance Notes</h2>
 * <p>The work is proportional to the drawn part, not to the whole text: the text is sanitized and
 * indexed in a window from its start that doubles until the cut is found, so a line of a million
 * characters in a column of forty costs about as much as a line of a hundred. The read limit
 * bounds the work by the budget also for a long run of zero-width characters or one cluster of
 * many combining marks. One {@code putString} call is made per line.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; {@link #draw(ScreenBuffer, int, int, int, String, Style)} may be called from any
 * thread, although a {@link ScreenBuffer} itself is not thread-safe.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * ScreenBuffer screen = new ScreenBuffer(10, 1);
 * Style style = Theme.dark().baseStyle();
 * screen.fill(0, 0, 3, 1, new Cell(" ", style));
 * int used = ClippedText.draw(screen, 0, 0, 3, "ab漢", style);
 * // used == 2: "a" and "b" are drawn, the ideograph would need columns 2 and 3
 * }</pre>
 *
 * @author Erik Pförtner
 * @see GraphemeLine
 * @see ScreenBuffer#putString(int, int, String, Style)
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class ClippedText {

    /**
     * The number of characters the first window holds beyond twice the budget.
     *
     * <p>Twice the budget plus this slack holds the whole cut for ordinary text, so that one window
     * is enough in the common case; it only matters for speed, never for the result.</p>
     */
    private static final int INITIAL_SLACK = 16;

    /**
     * Prevents instantiation; the class only has a static method.
     */
    private ClippedText() {
    }

    /**
     * Draws the longest prefix of whole characters of a text that fits in a number of columns.
     *
     * <p>The text is sanitized into a single line, then clusters are taken from its start as long as
     * the next one ends within {@code width} columns. The prefix is written with one
     * {@link ScreenBuffer#putString(int, int, String, Style)} starting at {@code (x, y)}. Nothing is
     * written for a zero budget or when the first cluster does not fit. If {@code y} lies outside the
     * buffer, nothing is written, but the covered columns are still computed and returned.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // A list row of 12 columns at (4, 2)
     * screen.fill(4, 2, 12, 1, new Cell(" ", style));
     * ClippedText.draw(screen, 4, 2, 12, item.name(), style);
     * }</pre>
     *
     * @param screen the buffer to draw into; must not be {@code null}
     * @param x      the column of the first drawn character; must not be negative
     * @param y      the row to draw into; must not be negative
     * @param width  the column budget; must not be negative
     * @param text   the text to draw; must not be {@code null}, may contain control characters
     * @param style  the style of every drawn cell; must not be {@code null}
     * @return the number of columns the drawn prefix covers, in {@code [0, width]}
     * @throws NullPointerException     if {@code screen}, {@code text} or {@code style} is
     *                                  {@code null}, checked in that order; the message names the
     *                                  parameter
     * @throws IllegalArgumentException if {@code x}, {@code y} or {@code width} is negative, checked in
     *                                  that order; the message is {@code "<name> must not be negative:
     *                                  <value>"}
     * @throws ArithmeticException      if {@code x} plus the covered columns overflows an {@code int};
     *                                  nothing is written in that case
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    public static int draw(@NotNull final ScreenBuffer screen,
                           @Range(from = 0, to = Integer.MAX_VALUE) final int x,
                           @Range(from = 0, to = Integer.MAX_VALUE) final int y,
                           @Range(from = 0, to = Integer.MAX_VALUE) final int width,
                           @NotNull final String text, @NotNull final Style style) {
        Objects.requireNonNull(screen, "screen");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(style, "style");
        requireNotNegative("x", x);
        requireNotNegative("y", y);
        requireNotNegative("width", width);
        if (width == 0) {
            return 0;
        }
        final int limit = readLimit(width);
        int end = (int) Math.min(Math.min(text.length(), 2L * width + INITIAL_SLACK), limit);
        while (true) {
            end = safeEnd(text, end);
            final GraphemeLine line = GraphemeLine.of(GraphemeLine.sanitize(text.substring(0, end)));
            final boolean whole = end == text.length();
            final boolean atLimit = !whole && end >= limit;
            int usable = line.clusterCount();
            if (atLimit && usable > 0
                    && line.cluster(usable - 1).codePointCount(0, line.cluster(usable - 1).length())
                    < Cell.MAX_SYMBOL_CODE_POINTS) {
                // The last cluster may go on behind the limit; only a cluster that already fills
                // a cell is final.
                usable--;
            }
            // Walking instead of ceilColumn(width): zero-width clusters share a column with their
            // neighbor, so only the walk finds the last cluster that still ends inside the budget.
            int count = 0;
            while (count < usable && line.column(count + 1) <= width) {
                count++;
            }
            // A cluster that does not fit is the cut. Every cluster before the last one of the
            // window is final, and the last one can only grow wider with more text, so the cut
            // found here is the cut of the whole text. If everything fit, the window was too
            // short, unless it already is the whole text or reached the read limit.
            if (count < line.clusterCount() || whole || atLimit) {
                if (count > 0) {
                    screen.putString(x, y, line.text().substring(0, line.start(count)), style);
                }
                return line.column(count);
            }
            end = (int) Math.min(Math.min(text.length(), 2L * end), limit);
        }
    }

    /**
     * Returns how many characters of a text {@link #draw(ScreenBuffer, int, int, int, String, Style)}
     * reads at most for a budget.
     *
     * <p>Two {@code char}s per code point and {@link Cell#MAX_SYMBOL_CODE_POINTS} code points per
     * cell: that much text fills every column of the budget, plus one cluster more to find the cut,
     * with clusters as long as a cell keeps them.</p>
     *
     * @param width the column budget; not negative
     * @return {@code 64 * (width + 1)}, at most {@link Integer#MAX_VALUE}
     */
    @VisibleForTesting
    @Range(from = 0, to = Integer.MAX_VALUE)
    static int readLimit(@Range(from = 0, to = Integer.MAX_VALUE) final int width) {
        return (int) Math.min(Integer.MAX_VALUE, (width + 1L) * 2 * Cell.MAX_SYMBOL_CODE_POINTS);
    }

    /**
     * Moves the end of a window over a character pair that must not be split.
     *
     * <p>The window must sanitize to a prefix of the sanitized whole text. A surrogate pair cut in
     * half would turn into U+FFFD, and a {@code "\r\n"} cut in half into two spaces instead of
     * one, so the end moves past the second half of either pair.</p>
     *
     * @param text the whole text; must not be {@code null}
     * @param end  the proposed end of the window, in {@code [0, text.length()]}
     * @return {@code end} or {@code end + 1}, never more than {@code text.length()}
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    private static int safeEnd(@NotNull final String text,
                               @Range(from = 0, to = Integer.MAX_VALUE) final int end) {
        if (end == 0 || end >= text.length()) {
            return end;
        }
        final char last = text.charAt(end - 1);
        final char next = text.charAt(end);
        if ((Character.isHighSurrogate(last) && Character.isLowSurrogate(next))
                || (last == '\r' && next == '\n')) {
            return end + 1;
        }
        return end;
    }

    /**
     * Rejects a negative argument.
     *
     * <p>Shared by the three integer checks so that their messages have one form.</p>
     *
     * @param name  the parameter name used in the message; must not be {@code null}
     * @param value the argument to check
     * @throws IllegalArgumentException if {@code value} is negative
     */
    private static void requireNotNegative(@NotNull final String name, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must not be negative: " + value);
        }
    }
}
