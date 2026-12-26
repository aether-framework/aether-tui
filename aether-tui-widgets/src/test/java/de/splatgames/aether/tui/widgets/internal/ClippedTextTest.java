package de.splatgames.aether.tui.widgets.internal;

import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Frame;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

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

}
