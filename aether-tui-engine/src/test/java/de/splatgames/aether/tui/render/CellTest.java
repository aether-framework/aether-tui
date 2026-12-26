package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for Cell: the BLANK constant, continuation cells, width measurement, symbol validation and
 * the factories.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class CellTest {

    @NotNull
    private static final Style RED = Style.DEFAULT.withForeground(Color.indexed(1));

    @Test
    void blankIsSpaceDefault() {
        assertEquals(" ", Cell.BLANK.symbol());
        assertEquals(Style.DEFAULT, Cell.BLANK.style());
        assertEquals(1, Cell.BLANK.width());
        assertFalse(Cell.BLANK.isContinuation());
    }

    @Test
    void continuationIsEmptyAndWidthZero() {
        Cell continuation = Cell.continuation(RED);
        assertEquals("", continuation.symbol());
        assertEquals(RED, continuation.style());
        assertTrue(continuation.isContinuation());
        assertEquals(0, continuation.width());
        assertEquals(continuation, new Cell("", RED));
    }

    @Test
    void wideSymbolWidthTwo() {
        assertEquals(2, new Cell("\u6F22", RED).width());
        assertEquals(2, new Cell("\uD83D\uDE00", RED).width());
        assertEquals(2, new Cell("\uD83C\uDDE9\uD83C\uDDEA", RED).width());
    }

    @Test
    void rejectsControl() {
        assertThrows(IllegalArgumentException.class, () -> new Cell("\u001B", RED));
        assertThrows(IllegalArgumentException.class, () -> new Cell("\n", RED));
        assertThrows(IllegalArgumentException.class, () -> new Cell("\r\n", RED));
        assertThrows(IllegalArgumentException.class, () -> new Cell("\u007F", RED));
        assertThrows(IllegalArgumentException.class, () -> new Cell("\u0085", RED));
    }

    @Test
    void rejectsLoneSurrogate() {
        assertThrows(IllegalArgumentException.class, () -> new Cell("\uD800", RED));
        assertThrows(IllegalArgumentException.class, () -> new Cell("\uDC00", RED));
        assertThrows(IllegalArgumentException.class, () -> new Cell("\uDE00\uD83D", RED));
    }

    @Test
    void rejectsTwoClusters() {
        assertThrows(IllegalArgumentException.class, () -> new Cell("ab", RED));
        assertThrows(IllegalArgumentException.class, () -> new Cell("\u6F22\u5B57", RED));
    }

    @Test
    void rejectsZeroWidthCluster() {
        assertThrows(IllegalArgumentException.class, () -> new Cell("\u0301", RED));
        assertThrows(IllegalArgumentException.class, () -> new Cell("\u200B", RED));
        assertThrows(IllegalArgumentException.class, () -> new Cell("\u0301\u0301", RED));
    }

    @Test
    void acceptsCombiningCluster() {
        Cell cell = new Cell("e\u0301", RED);
        assertEquals("e\u0301", cell.symbol());
        assertEquals(1, cell.width());
    }

    @Test
    void acceptsZwjFamily() {
        Cell cell = new Cell("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67", RED);
        assertEquals(2, cell.width());
        assertEquals(1, new Cell("\u2764\uFE0F", RED).width());
    }

    @Test
    void ofCodePointBuildsCell() {
        assertEquals(new Cell("A", RED), Cell.of('A', RED));
        assertEquals(new Cell("\uD83D\uDE00", RED), Cell.of(0x1F600, RED));
        assertThrows(IllegalArgumentException.class, () -> Cell.of(0x1B, RED));
        assertThrows(IllegalArgumentException.class, () -> Cell.of(0x0301, RED));
    }

    @Test
    void ofRejectsInvalidCodePoint() {
        assertThrows(IllegalArgumentException.class, () -> Cell.of(-1, RED));
        assertThrows(IllegalArgumentException.class, () -> Cell.of(0x110000, RED));
    }

    @Test
    void withStyleKeepsSymbol() {
        Cell cell = new Cell("\u6F22", Style.DEFAULT).withStyle(RED);
        assertEquals(new Cell("\u6F22", RED), cell);
        assertEquals(Cell.continuation(RED), Cell.continuation(Style.DEFAULT).withStyle(RED));
    }

    @Test
    void nullsRejected() {
        assertEquals("symbol", assertThrows(NullPointerException.class, () -> new Cell(null, RED)).getMessage());
        assertEquals("style", assertThrows(NullPointerException.class, () -> new Cell("a", null)).getMessage());
        assertThrows(NullPointerException.class, () -> Cell.of('a', null));
        assertThrows(NullPointerException.class, () -> Cell.continuation(null));
        assertThrows(NullPointerException.class, () -> Cell.BLANK.withStyle(null));
    }

    @Test
    @DisplayName("rejects U+2028 LINE SEPARATOR and U+2029 PARAGRAPH SEPARATOR")
    void rejectsLineAndParagraphSeparators() {
        final IllegalArgumentException line = assertThrows(IllegalArgumentException.class,
                () -> new Cell("\u2028", Style.DEFAULT));
        final IllegalArgumentException paragraph = assertThrows(IllegalArgumentException.class,
                () -> Cell.of(0x2029, Style.DEFAULT));
        final IllegalArgumentException combined = assertThrows(IllegalArgumentException.class,
                () -> new Cell("a\u2028", Style.DEFAULT));

        assertEquals("symbol contains line or paragraph separator U+2028", line.getMessage());
        assertEquals("symbol contains line or paragraph separator U+2029", paragraph.getMessage());
        assertEquals("symbol contains line or paragraph separator U+2028", combined.getMessage());
    }

    @Test
    @DisplayName("accepts a symbol of exactly MAX_SYMBOL_CODE_POINTS code points")
    void acceptsSymbolAtTheLimit() {
        final String symbol = "a" + "\u0301".repeat(31);

        final Cell cell = new Cell(symbol, Style.DEFAULT);

        assertEquals(32, Cell.MAX_SYMBOL_CODE_POINTS);
        assertEquals(symbol, cell.symbol());
        assertEquals(1, cell.width());
    }

    @Test
    @DisplayName("rejects a symbol of one code point more than MAX_SYMBOL_CODE_POINTS")
    void rejectsSymbolOverTheLimit() {
        final IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> new Cell("a" + "\u0301".repeat(32), Style.DEFAULT));

        assertEquals("symbol has more than 32 code points", thrown.getMessage());
    }

    @Test
    @DisplayName("counts code points, not chars, against the limit")
    void limitCountsCodePoints() {
        // 1 + 31 supplementary code points: 63 chars but 32 code points (tag characters of a flag).
        final String symbol = "\uD83C\uDFF4" + "\uDB40\uDC67".repeat(31);

        assertEquals(symbol, new Cell(symbol, Style.DEFAULT).symbol());
        assertThrows(IllegalArgumentException.class, () -> new Cell(symbol + "\uDB40\uDC67", Style.DEFAULT));
    }
}
