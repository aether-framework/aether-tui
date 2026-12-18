package de.splatgames.aether.tui.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link Modifiers}: its constants, {@link Modifiers#isNone()}, {@link Modifiers#plus(Modifiers)}
 * and its value equality.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class ModifiersTest {

    @Test
    void constantsHaveExactlyOneFlag() {
        assertEquals(new Modifiers(true, false, false, false), Modifiers.SHIFT);
        assertEquals(new Modifiers(false, true, false, false), Modifiers.ALT);
        assertEquals(new Modifiers(false, false, true, false), Modifiers.CONTROL);
        assertEquals(new Modifiers(false, false, false, true), Modifiers.META);
        assertEquals(new Modifiers(false, false, false, false), Modifiers.NONE);
    }

    @Test
    void noneIsNone() {
        assertTrue(Modifiers.NONE.isNone());
        assertFalse(Modifiers.SHIFT.isNone());
        assertFalse(Modifiers.ALT.isNone());
        assertFalse(Modifiers.CONTROL.isNone());
        assertFalse(Modifiers.META.isNone());
        assertFalse(new Modifiers(true, true, true, true).isNone());
    }

    @Test
    void plusIsComponentWiseOr() {
        assertEquals(new Modifiers(true, true, false, false), Modifiers.SHIFT.plus(Modifiers.ALT));
        assertEquals(new Modifiers(false, false, true, true), Modifiers.CONTROL.plus(Modifiers.META));
        assertEquals(Modifiers.SHIFT, Modifiers.SHIFT.plus(Modifiers.SHIFT));
        assertEquals(Modifiers.CONTROL, Modifiers.NONE.plus(Modifiers.CONTROL));
        assertEquals(Modifiers.CONTROL, Modifiers.CONTROL.plus(Modifiers.NONE));
        assertEquals(new Modifiers(true, true, true, true),
                new Modifiers(true, false, true, false).plus(new Modifiers(false, true, false, true)));
    }

    @Test
    void plusNullRejected() {
        NullPointerException e = assertThrows(NullPointerException.class, () -> Modifiers.NONE.plus(null));
        assertEquals("other", e.getMessage());
    }

    @Test
    void recordEquality() {
        assertEquals(Modifiers.CONTROL, new Modifiers(false, false, true, false));
        assertEquals(Modifiers.CONTROL.hashCode(), new Modifiers(false, false, true, false).hashCode());
        assertNotEquals(Modifiers.CONTROL, Modifiers.ALT);
    }
}
