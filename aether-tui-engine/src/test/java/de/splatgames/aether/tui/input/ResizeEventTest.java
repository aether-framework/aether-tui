package de.splatgames.aether.tui.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests {@link ResizeEvent}: rejection of negative dimensions, acceptance of zero, and the order of
 * its components.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class ResizeEventTest {

    @Test
    void negativeRejected() {
        IllegalArgumentException columns = assertThrows(IllegalArgumentException.class, () -> new ResizeEvent(-1, 0));
        assertEquals("columns must not be negative: -1", columns.getMessage());
        IllegalArgumentException rows = assertThrows(IllegalArgumentException.class, () -> new ResizeEvent(0, -1));
        assertEquals("rows must not be negative: -1", rows.getMessage());
    }

    @Test
    void zeroAllowed() {
        ResizeEvent empty = new ResizeEvent(0, 0);
        assertEquals(0, empty.columns());
        assertEquals(0, empty.rows());
    }

    @Test
    void componentOrderIsColumnsThenRows() {
        ResizeEvent event = new ResizeEvent(80, 24);
        assertEquals(80, event.columns());
        assertEquals(24, event.rows());
        assertNotEquals(new ResizeEvent(24, 80), event);
        assertEquals("ResizeEvent[columns=80, rows=24]", event.toString());
    }
}
