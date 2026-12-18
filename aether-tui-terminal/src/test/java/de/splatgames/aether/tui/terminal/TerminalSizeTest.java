package de.splatgames.aether.tui.terminal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link TerminalSize}: validation of negative dimensions and its messages, zero dimensions,
 * {@link TerminalSize#isEmpty()}, and the rows-then-columns component order.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class TerminalSizeTest {

    @Test
    void zeroDimensionsAllowed() {
        final TerminalSize size = new TerminalSize(0, 0);
        assertEquals(0, size.rows());
        assertEquals(0, size.columns());
    }

    @Test
    void negativeRowsRejectedWithMessage() {
        final IllegalArgumentException e =
                assertThrows(IllegalArgumentException.class, () -> new TerminalSize(-1, 80));
        assertEquals("rows must not be negative: -1", e.getMessage());
    }

    @Test
    void negativeColumnsRejectedWithMessage() {
        final IllegalArgumentException e =
                assertThrows(IllegalArgumentException.class, () -> new TerminalSize(24, -1));
        assertEquals("columns must not be negative: -1", e.getMessage());
    }

    @Test
    void isEmptyWhenEitherDimensionZero() {
        assertTrue(new TerminalSize(0, 80).isEmpty());
        assertTrue(new TerminalSize(24, 0).isEmpty());
        assertTrue(new TerminalSize(0, 0).isEmpty());
    }

    @Test
    void isEmptyFalseForPositive() {
        assertFalse(new TerminalSize(1, 1).isEmpty());
        assertFalse(new TerminalSize(65535, 65535).isEmpty());
    }

    @Test
    void componentOrderIsRowsThenColumns() {
        final TerminalSize size = new TerminalSize(24, 80);
        assertEquals(24, size.rows());
        assertEquals(80, size.columns());
        assertEquals("TerminalSize[rows=24, columns=80]", size.toString());
        assertEquals(new TerminalSize(24, 80), size);
        assertFalse(new TerminalSize(80, 24).equals(size));
    }
}
