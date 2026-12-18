package de.splatgames.aether.tui.view;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionTest {

    private static void assertIae(@NotNull final String message, @NotNull final Executable call) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, call);
        assertEquals(message, e.getMessage());
    }

    @Test
    void rejectsNegativeComponents() {
        assertIae("x must not be negative: -1", () -> new Region(-1, 0, 1, 1));
        assertIae("y must not be negative: -2", () -> new Region(0, -2, 1, 1));
        assertIae("width must not be negative: -3", () -> new Region(0, 0, -3, 1));
        assertIae("height must not be negative: -4", () -> new Region(0, 0, 1, -4));
        assertIae("x must not be negative: -1", () -> new Region(-1, -1, -1, -1));
    }

    @Test
    void rejectsOverflowingExtent() {
        assertIae("x + width exceeds Integer.MAX_VALUE", () -> new Region(Integer.MAX_VALUE, 0, 1, 1));
        assertIae("y + height exceeds Integer.MAX_VALUE", () -> new Region(0, Integer.MAX_VALUE, 1, 1));
        assertIae("x + width exceeds Integer.MAX_VALUE",
                () -> new Region(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE));
        new Region(Integer.MAX_VALUE - 5, 0, 5, 1);
    }

    @Test
    void maxValueWithZeroExtentAllowed() {
        Region region = new Region(Integer.MAX_VALUE, 0, 0, 0);
        assertFalse(region.contains(Integer.MAX_VALUE, 0));
        assertTrue(region.isEmpty());
        Region wide = new Region(0, 0, Integer.MAX_VALUE, Integer.MAX_VALUE);
        assertTrue(wide.contains(Integer.MAX_VALUE - 1, Integer.MAX_VALUE - 1));
        assertFalse(wide.contains(Integer.MAX_VALUE, 0));
    }

    @Test
    void containsBoundaries() {
        Region box = new Region(0, 0, 3, 3);
        assertTrue(box.contains(0, 0));
        assertTrue(box.contains(2, 2));
        assertFalse(box.contains(3, 0));
        assertFalse(box.contains(0, 3));
        Region offset = new Region(10, 5, 20, 4);
        assertTrue(offset.contains(10, 5));
        assertTrue(offset.contains(29, 8));
        assertFalse(offset.contains(9, 5));
        assertFalse(offset.contains(30, 5));
        assertFalse(offset.contains(10, 4));
        assertFalse(offset.contains(10, 9));
    }

    @Test
    void emptyRegionContainsNothing() {
        Region zeroWidth = new Region(2, 2, 0, 5);
        Region zeroHeight = new Region(2, 2, 5, 0);
        assertTrue(zeroWidth.isEmpty());
        assertTrue(zeroHeight.isEmpty());
        assertFalse(new Region(2, 2, 1, 1).isEmpty());
        assertFalse(zeroWidth.contains(2, 2));
        assertFalse(zeroHeight.contains(2, 2));
    }

    @Test
    void negativeCoordinatesAreOutside() {
        Region box = new Region(0, 0, 3, 3);
        assertFalse(box.contains(-1, 0));
        assertFalse(box.contains(0, -1));
        assertFalse(box.contains(Integer.MIN_VALUE, Integer.MIN_VALUE));
        assertFalse(new Region(5, 5, 3, 3).contains(Integer.MIN_VALUE, 6));
    }
}
