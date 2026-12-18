package de.splatgames.aether.tui.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for Color: the range checks of the indexed and RGB factories, the hex packing, the equality
 * of default colors and the interpolation rules of lerp.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class ColorTest {

    @Test
    void indexedRejectsNegativeAnd256() {
        assertThrows(IllegalArgumentException.class, () -> Color.indexed(-1));
        assertThrows(IllegalArgumentException.class, () -> Color.indexed(256));
        assertThrows(IllegalArgumentException.class, () -> new Color.Indexed(256));
        assertEquals(0, ((Color.Indexed) Color.indexed(0)).index());
        assertEquals(255, ((Color.Indexed) Color.indexed(255)).index());
    }

    @Test
    void rgbRejectsComponentOutOfRange() {
        IllegalArgumentException red = assertThrows(IllegalArgumentException.class, () -> Color.rgb(256, 0, 0));
        assertTrue(red.getMessage().contains("red"), red.getMessage());
        IllegalArgumentException green = assertThrows(IllegalArgumentException.class, () -> Color.rgb(0, -1, 0));
        assertTrue(green.getMessage().contains("green"), green.getMessage());
        IllegalArgumentException blue = assertThrows(IllegalArgumentException.class, () -> Color.rgb(0, 0, 256));
        assertTrue(blue.getMessage().contains("blue"), blue.getMessage());
        assertEquals(new Color.Rgb(255, 255, 255), Color.rgb(255, 255, 255));
        assertEquals(new Color.Rgb(0, 0, 0), Color.rgb(0, 0, 0));
    }

    @Test
    void hexPacksComponents() {
        assertEquals(Color.rgb(0x1E, 0x2F, 0x3A), Color.hex(0x1E2F3A));
        assertEquals(Color.rgb(0, 0, 0), Color.hex(0));
        assertEquals(Color.rgb(255, 255, 255), Color.hex(0xFFFFFF));
    }

    @Test
    void hexRejectsBitsAbove24() {
        assertThrows(IllegalArgumentException.class, () -> Color.hex(0x1000000));
        assertThrows(IllegalArgumentException.class, () -> Color.hex(0x7F000000));
    }

    @Test
    void hexRejectsNegative() {
        assertThrows(IllegalArgumentException.class, () -> Color.hex(-1));
        assertThrows(IllegalArgumentException.class, () -> Color.hex(Integer.MIN_VALUE));
    }

    @Test
    void defaultInstancesAreEqual() {
        assertEquals(Color.DEFAULT, new Color.Default());
        assertEquals(Color.DEFAULT.hashCode(), new Color.Default().hashCode());
    }

    @Test
    void lerpRgbMidpointRoundsHalfUp() {
        assertEquals(Color.rgb(128, 128, 128), Color.lerp(Color.rgb(0, 0, 0), Color.rgb(255, 255, 255), 0.5));
        assertEquals(Color.rgb(25, 125, 75), Color.lerp(Color.rgb(0, 100, 50), Color.rgb(100, 200, 150), 0.25));
        assertEquals(Color.rgb(2, 2, 1), Color.lerp(Color.rgb(0, 3, 0), Color.rgb(3, 0, 1), 0.5));
    }

    @Test
    void lerpEndpointsReturnFromAndTo() {
        Color from = Color.rgb(10, 20, 30);
        Color to = Color.rgb(200, 100, 0);
        assertEquals(from, Color.lerp(from, to, 0.0));
        assertEquals(to, Color.lerp(from, to, 1.0));
    }

    @Test
    void lerpMixedKindsSwitchesOnlyAtOne() {
        Color from = Color.indexed(1);
        Color to = Color.indexed(2);
        assertSame(from, Color.lerp(from, to, 0.0));
        assertSame(from, Color.lerp(from, to, 0.999));
        assertSame(to, Color.lerp(from, to, 1.0));

        Color rgb = Color.rgb(1, 2, 3);
        assertSame(Color.DEFAULT, Color.lerp(Color.DEFAULT, rgb, 0.5));
        assertSame(rgb, Color.lerp(Color.DEFAULT, rgb, 1.0));
        assertSame(rgb, Color.lerp(rgb, Color.indexed(4), 0.5));
    }

    @Test
    void lerpRejectsNaNAndOutOfRange() {
        Color a = Color.rgb(0, 0, 0);
        Color b = Color.rgb(1, 1, 1);
        assertThrows(IllegalArgumentException.class, () -> Color.lerp(a, b, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> Color.lerp(a, b, -0.0001));
        assertThrows(IllegalArgumentException.class, () -> Color.lerp(a, b, 1.0001));
        assertThrows(IllegalArgumentException.class, () -> Color.lerp(Color.DEFAULT, b, Double.NaN));
    }

    @Test
    void lerpRejectsNull() {
        NullPointerException from = assertThrows(NullPointerException.class,
                () -> Color.lerp(null, Color.DEFAULT, 0.5));
        assertEquals("from", from.getMessage());
        NullPointerException to = assertThrows(NullPointerException.class,
                () -> Color.lerp(Color.DEFAULT, null, 0.5));
        assertEquals("to", to.getMessage());
    }
}
