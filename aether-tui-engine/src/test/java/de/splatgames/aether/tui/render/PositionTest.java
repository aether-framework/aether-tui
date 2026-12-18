package de.splatgames.aether.tui.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for Position: the validation of its coordinates in the compact constructor and its value
 * semantics.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class PositionTest {

    @Test
    void negativeCoordinatesRejected() {
        assertThrows(IllegalArgumentException.class, () -> new Position(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> new Position(0, -1));
        assertThrows(IllegalArgumentException.class, () -> new Position(Integer.MIN_VALUE, Integer.MIN_VALUE));
    }

    @Test
    void zeroAccepted() {
        Position origin = new Position(0, 0);
        assertEquals(0, origin.x());
        assertEquals(0, origin.y());
        assertEquals(new Position(3, 4), new Position(3, 4));
    }
}
