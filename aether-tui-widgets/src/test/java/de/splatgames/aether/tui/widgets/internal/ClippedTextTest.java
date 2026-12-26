package de.splatgames.aether.tui.widgets.internal;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Frame;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the cut rule of {@link ClippedText}. Non-ASCII text is written as escapes so that every
 * test input is visible in the source.
 */
class ClippedTextTest {

    private static final String HAN = "\u6F22";
    private static final String ZWSP = "\u200B";

    @NotNull
    private static final Style STYLE = Style.DEFAULT.withBold(true);

    @NotNull
    private static final Style MARK = Style.DEFAULT.withItalic(true);

    @NotNull
    private static ScreenBuffer marked(final int width, final int height) {
        ScreenBuffer screen = new ScreenBuffer(width, height);
        screen.fill(0, 0, width, height, new Cell("x", MARK));
        return screen;
    }

    private static void assertCell(@NotNull final ScreenBuffer screen, final int x, @NotNull final String symbol,
                                   @NotNull final Style style) {
        assertEquals(symbol, screen.get(x, 0).symbol(), "symbol at " + x);
        assertEquals(style, screen.get(x, 0).style(), "style at " + x);
    }

    @Test
    void drawsTextThatFits() {
        ScreenBuffer screen = marked(10, 1);

        int used = ClippedText.draw(screen, 2, 0, 5, "abc", STYLE);

        assertEquals(3, used);
        assertCell(screen, 1, "x", MARK);
        assertCell(screen, 2, "a", STYLE);
        assertCell(screen, 3, "b", STYLE);
        assertCell(screen, 4, "c", STYLE);
        assertCell(screen, 5, "x", MARK);
    }

    @Test
    void returnsColumnsCovered() {
        assertEquals(4, ClippedText.draw(new ScreenBuffer(10, 1), 0, 0, 4, HAN + HAN, STYLE));
        assertEquals(2, ClippedText.draw(new ScreenBuffer(10, 1), 0, 0, 3, HAN + HAN, STYLE));
        assertEquals(0, ClippedText.draw(new ScreenBuffer(10, 1), 0, 0, 1, HAN, STYLE));
        assertEquals(0, ClippedText.draw(new ScreenBuffer(10, 1), 0, 0, 5, "", STYLE));
    }

    @Test
    void cutsBeforeWideCharacterThatDoesNotFit() {
        ScreenBuffer screen = marked(10, 1);

        int used = ClippedText.draw(screen, 0, 0, 3, "ab" + HAN, STYLE);

        assertEquals(2, used);
        assertCell(screen, 0, "a", STYLE);
        assertCell(screen, 1, "b", STYLE);
        assertCell(screen, 2, "x", MARK);
        assertCell(screen, 3, "x", MARK);

        ScreenBuffer exact = marked(10, 1);
        assertEquals(3, ClippedText.draw(exact, 0, 0, 3, "a" + HAN, STYLE));
        assertCell(exact, 0, "a", STYLE);
        assertCell(exact, 1, HAN, STYLE);
        assertTrue(exact.get(2, 0).isContinuation());
        assertCell(exact, 3, "x", MARK);
    }

    @Test
    void zeroWidthIsNoOp() {
        ScreenBuffer screen = marked(5, 1);
        Frame before = screen.toFrame();

        assertEquals(0, ClippedText.draw(screen, 0, 0, 0, "abc", STYLE));

        assertEquals(before, screen.toFrame());
    }

    @Test
    void sanitizesControlsBeforeMeasuring() {
        ScreenBuffer screen = marked(10, 1);

        assertEquals(3, ClippedText.draw(screen, 0, 0, 10, "a\nb", STYLE));
        assertCell(screen, 0, "a", STYLE);
        assertCell(screen, 1, " ", STYLE);
        assertCell(screen, 2, "b", STYLE);
        assertCell(screen, 3, "x", MARK);

        ScreenBuffer removed = marked(10, 1);
        assertEquals(2, ClippedText.draw(removed, 0, 0, 10, "a\u0007b", STYLE));
        assertCell(removed, 0, "a", STYLE);
        assertCell(removed, 1, "b", STYLE);
        assertCell(removed, 2, "x", MARK);
    }

    @Test
    void doesNotTouchCellsPastWidth() {
        ScreenBuffer screen = marked(10, 1);

        assertEquals(3, ClippedText.draw(screen, 1, 0, 3, "abcdef", STYLE));

        assertCell(screen, 0, "x", MARK);
        assertCell(screen, 1, "a", STYLE);
        assertCell(screen, 3, "c", STYLE);
        assertCell(screen, 4, "x", MARK);
        assertCell(screen, 5, "x", MARK);
    }

    @Test
    void rowOutsideBufferWritesNothingAndReturnsWidth() {
        ScreenBuffer screen = marked(5, 2);
        Frame before = screen.toFrame();

        assertEquals(3, ClippedText.draw(screen, 0, 5, 10, "abc", STYLE));

        assertEquals(before, screen.toFrame());
    }

    @Test
    void zeroWidthClusterAtCutIsHarmless() {
        ScreenBuffer screen = marked(10, 1);

        assertEquals(2, ClippedText.draw(screen, 0, 0, 2, "ab" + ZWSP + "c", STYLE));

        assertCell(screen, 0, "a", STYLE);
        assertCell(screen, 1, "b", STYLE);
        assertCell(screen, 2, "x", MARK);

        ScreenBuffer trailing = marked(10, 1);
        assertEquals(1, ClippedText.draw(trailing, 0, 0, 2, "a" + ZWSP + HAN, STYLE));
        assertCell(trailing, 0, "a", STYLE);
        assertCell(trailing, 1, "x", MARK);
    }

    @Test
    void rejectsNullsAndNegativeArguments() {
        ScreenBuffer screen = new ScreenBuffer(5, 1);

        assertEquals("screen", assertThrows(NullPointerException.class,
                () -> ClippedText.draw(null, 0, 0, 1, null, null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> ClippedText.draw(screen, -1, 0, 1, null, null)).getMessage());
        assertEquals("style", assertThrows(NullPointerException.class,
                () -> ClippedText.draw(screen, -1, 0, 1, "a", null)).getMessage());
        assertEquals("x must not be negative: -1", assertThrows(IllegalArgumentException.class,
                () -> ClippedText.draw(screen, -1, -2, -3, "a", STYLE)).getMessage());
        assertEquals("y must not be negative: -2", assertThrows(IllegalArgumentException.class,
                () -> ClippedText.draw(screen, 0, -2, -3, "a", STYLE)).getMessage());
        assertEquals("width must not be negative: -3", assertThrows(IllegalArgumentException.class,
                () -> ClippedText.draw(screen, 0, 0, -3, "a", STYLE)).getMessage());
    }

    @Test
    @DisplayName("U+2028 and U+2029 are drawn as spaces")
    void drawsLineAndParagraphSeparatorsAsSpaces() {
        final ScreenBuffer screen = marked(10, 1);

        final int used = ClippedText.draw(screen, 0, 0, 10, "a\u2028b\u2029c", STYLE);

        assertEquals(5, used);
        assertCell(screen, 1, " ", STYLE);
        assertCell(screen, 3, " ", STYLE);
        assertCell(screen, 4, "c", STYLE);
    }

    @Test
    @DisplayName("of a line of a million characters, the part that fits is drawn")
    void drawsThePrefixOfAVeryLongLine() {
        final ScreenBuffer screen = marked(45, 1);
        final String text = (HAN + "ab").repeat(250_000) + "\u001B[2J";

        final int used = ClippedText.draw(screen, 0, 0, 40, text, STYLE);

        assertEquals(40, used);
        assertCell(screen, 0, HAN, STYLE);
        assertCell(screen, 2, "a", STYLE);
        assertCell(screen, 3, "b", STYLE);
        assertCell(screen, 39, "b", STYLE);
        assertCell(screen, 40, "x", MARK);
    }

    @Test
    @DisplayName("a CR LF pair at the end of the first window becomes one space")
    void crLfAcrossTheFirstWindowIsOneSpace() {
        // The first window is 2 * 4 + 16 = 24 chars: it ends between CR and LF.
        final String text = "a".repeat(23) + "\r\n" + "z";

        assertEquals(expected(text, 30), actual(text, 30));
    }

    @Test
    @DisplayName("a surrogate pair at the end of the first window stays one character")
    void surrogatePairAcrossTheFirstWindowStaysWhole() {
        final String text = "\u0301".repeat(23) + "\uD83D\uDE00" + "z";

        assertEquals(expected(text, 4), actual(text, 4));
    }

    @Test
    @DisplayName("a cluster that grows past the first window is measured whole")
    void clusterAcrossTheFirstWindowIsMeasuredWhole() {
        // The spacing mark after the window joins the cluster and makes it two columns wide.
        final String text = "abc" + "e" + "\u0301".repeat(25) + "\u093E" + "z";

        assertEquals(expected(text, 4), actual(text, 4));
        assertEquals(3, actual(text, 4).used());
    }

    /**
     * What the cut of ClippedText draws: the frame and the covered columns.
     *
     * @param frame the buffer after drawing
     * @param used  the returned number of columns
     */
    private record Drawn(@NotNull Frame frame, int used) {
    }

    /**
     * Draws with ClippedText into a fresh marked buffer.
     */
    @NotNull
    private static Drawn actual(@NotNull final String text, final int width) {
        final ScreenBuffer screen = marked(width + 4, 1);
        final int used = ClippedText.draw(screen, 1, 0, width, text, STYLE);
        return new Drawn(screen.toFrame(), used);
    }

    /**
     * The cut as defined before the drawing became lazy: index the whole sanitized text, walk
     * the clusters while they fit, write the prefix. The reference for the differential tests.
     */
    @NotNull
    private static Drawn expected(@NotNull final String text, final int width) {
        final ScreenBuffer screen = marked(width + 4, 1);
        final GraphemeLine line = GraphemeLine.of(GraphemeLine.sanitize(text));
        int count = 0;
        while (count < line.clusterCount() && line.column(count + 1) <= width) {
            count++;
        }
        if (count > 0 && width > 0) {
            screen.putString(1, 0, line.text().substring(0, line.start(count)), STYLE);
        }
        return new Drawn(screen.toFrame(), width == 0 ? 0 : line.column(count));
    }

    /**
     * Code points and short texts that exercise sanitizing and segmentation, including pairs
     * that must not be split at a window end.
     */
    @NotNull
    private static final String[] TRICKY = {
            "a", "b", " ", "\n", "\r", "\r\n", "\t", "\u001B", "\u0085", "\u009B", "\u2028", "\u2029",
            "\uD800", "\uDC00", "\u0301", "\u200B", "\u200D", "\uFE0F", HAN, "\uD83D\uDE00",
            "\uD83C\uDDE9", "\uD83C\uDDEA", "\u1100", "\u1161", "\u11A8", "\u0915", "\u094D", "\u093E",
            "\uD83C\uDFF4", "\uDB40\uDC67", "\u0600"
    };

    @NotNull
    private static String randomText(@NotNull final SplittableRandom random) {
        final StringBuilder text = new StringBuilder();
        final int pieces = random.nextInt(120);
        for (int i = 0; i < pieces; i++) {
            final String piece = TRICKY[random.nextInt(TRICKY.length)];
            text.append(random.nextInt(15) == 0 ? piece.repeat(1 + random.nextInt(50)) : piece);
        }
        return text.toString();
    }

    @Test
    @DisplayName("a run of zero-width characters before the cut is read only up to the limit")
    void zeroWidthRunIsReadOnlyUpToTheLimit() {
        final ScreenBuffer screen = marked(10, 1);

        final int used = ClippedText.draw(screen, 0, 0, 5, ZWSP.repeat(100_000) + "abc", STYLE);

        assertEquals(0, used);
        assertCell(screen, 0, "x", MARK);
    }

    @Test
    @DisplayName("an over-long cluster is drawn with the code points a cell keeps, and reading stops at the limit")
    void overLongClusterIsReadOnlyUpToTheLimit() {
        final ScreenBuffer screen = marked(10, 1);

        final int used = ClippedText.draw(screen, 0, 0, 5, "a" + "\u0301".repeat(100_000) + "b", STYLE);

        assertEquals(1, used);
        assertCell(screen, 0, "a" + "\u0301".repeat(31), STYLE);
        assertCell(screen, 1, "x", MARK);
    }

    @Test
    @DisplayName("the read limit is 64 characters per column plus 64")
    void readLimitIsSixtyFourPerColumn() {
        assertEquals(64, ClippedText.readLimit(0));
        assertEquals(64 * 41, ClippedText.readLimit(40));
        assertEquals(Integer.MAX_VALUE, ClippedText.readLimit(Integer.MAX_VALUE));
    }

    /**
     * The cut with the read limit, written plainly: one window of exactly the limit, the last
     * cluster left out if the text goes on and it is shorter than a cell keeps. The reference for
     * the doubling windows of ClippedText.
     */
    @NotNull
    private static Drawn bounded(@NotNull final String text, final int width) {
        final ScreenBuffer screen = marked(width + 4, 1);
        if (width == 0) {
            return new Drawn(screen.toFrame(), 0);
        }
        int end = Math.min(text.length(), ClippedText.readLimit(width));
        if (end > 0 && end < text.length() && ((Character.isHighSurrogate(text.charAt(end - 1))
                && Character.isLowSurrogate(text.charAt(end))) || (text.charAt(end - 1) == '\r'
                && text.charAt(end) == '\n'))) {
            end++;
        }
        final GraphemeLine line = GraphemeLine.of(GraphemeLine.sanitize(text.substring(0, end)));
        int usable = line.clusterCount();
        if (end < text.length() && usable > 0) {
            final String last = line.cluster(usable - 1);
            if (last.codePointCount(0, last.length()) < 32) {
                usable--;
            }
        }
        int count = 0;
        while (count < usable && line.column(count + 1) <= width) {
            count++;
        }
        if (count > 0) {
            screen.putString(1, 0, line.text().substring(0, line.start(count)), STYLE);
        }
        return new Drawn(screen.toFrame(), line.column(count));
    }

    /**
     * Checks the cut rules for one input: equal to the plain bounded cut; equal to the cut of
     * the whole text when the text fits the read limit; otherwise a prefix of it.
     */
    private static void assertCutRules(@NotNull final String text, final int width, @NotNull final String context) {
        final Drawn actual = actual(text, width);
        final Drawn whole = expected(text, width);

        assertEquals(bounded(text, width), actual, context + ": bounded cut");
        if (text.length() <= ClippedText.readLimit(width)) {
            assertEquals(whole, actual, context + ": whole cut");
        } else {
            assertTrue(actual.used() <= whole.used(), context + ": covers more than the whole cut");
            for (int column = 1; column < 1 + actual.used(); column++) {
                assertEquals(whole.frame().cell(column, 0), actual.frame().cell(column, 0),
                        context + ": cell " + column);
            }
        }
    }

    @Test
    @DisplayName("for random texts and budgets, the lazy cut follows the cut rules")
    void lazyCutFollowsTheRulesForRandomTexts() {
        for (long seed = 1; seed <= 5_000; seed++) {
            final SplittableRandom random = new SplittableRandom(seed);
            final String text = randomText(random);
            final int width = random.nextInt(25);
            assertCutRules(text, width, "seed " + seed);
        }
    }

    @FuzzTest(maxDuration = "30s")
    void lazyCutFollowsTheRulesForAnyText(@NotNull final FuzzedDataProvider data) {
        final int width = data.consumeInt(0, 60);
        final String text = data.consumeRemainingAsString();
        assertCutRules(text, width, "fuzz");
    }
}
