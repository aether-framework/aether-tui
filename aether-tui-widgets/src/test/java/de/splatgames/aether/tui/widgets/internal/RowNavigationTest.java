package de.splatgames.aether.tui.widgets.internal;

import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Covers the selection targets and the sticky window arithmetic of {@link RowNavigation}.
 */
class RowNavigationTest {

    private static final int MAX = Integer.MAX_VALUE;

    private static void assertIae(@NotNull final String message, @NotNull final Executable call) {
        assertEquals(message, assertThrows(IllegalArgumentException.class, call).getMessage());
    }

    @Test
    void isNavigationTrueForSixKeysOnly() {
        Set<SpecialKeyType> navigation = EnumSet.of(SpecialKeyType.UP, SpecialKeyType.DOWN, SpecialKeyType.HOME,
                SpecialKeyType.END, SpecialKeyType.PAGE_UP, SpecialKeyType.PAGE_DOWN);
        assertEquals(14, SpecialKeyType.values().length);
        for (SpecialKeyType type : SpecialKeyType.values()) {
            assertEquals(navigation.contains(type), RowNavigation.isNavigation(type), type.name());
        }
        assertEquals("type", assertThrows(NullPointerException.class,
                () -> RowNavigation.isNavigation(null)).getMessage());
    }

    @Test
    void upDownClampAtEnds() {
        assertEquals(4, RowNavigation.target(SpecialKeyType.UP, 5, 10, 3));
        assertEquals(0, RowNavigation.target(SpecialKeyType.UP, 0, 10, 3));
        assertEquals(6, RowNavigation.target(SpecialKeyType.DOWN, 5, 10, 3));
        assertEquals(9, RowNavigation.target(SpecialKeyType.DOWN, 9, 10, 1));
        assertEquals(0, RowNavigation.target(SpecialKeyType.DOWN, 0, 1, 1));
        assertEquals(MAX - 1, RowNavigation.target(SpecialKeyType.DOWN, MAX - 1, MAX, 1));
    }

    @Test
    void homeEnd() {
        assertEquals(0, RowNavigation.target(SpecialKeyType.HOME, 7, 10, 3));
        assertEquals(9, RowNavigation.target(SpecialKeyType.END, 2, 10, 3));
        assertEquals(0, RowNavigation.target(SpecialKeyType.END, 0, 1, 3));
    }

    @Test
    void pageUpPageDownClamp() {
        assertEquals(0, RowNavigation.target(SpecialKeyType.PAGE_UP, 3, 10, 5));
        assertEquals(0, RowNavigation.target(SpecialKeyType.PAGE_UP, 5, 10, 5));
        assertEquals(1, RowNavigation.target(SpecialKeyType.PAGE_UP, 6, 10, 5));
        assertEquals(7, RowNavigation.target(SpecialKeyType.PAGE_DOWN, 2, 10, 5));
        assertEquals(9, RowNavigation.target(SpecialKeyType.PAGE_DOWN, 4, 10, 5));
        assertEquals(9, RowNavigation.target(SpecialKeyType.PAGE_DOWN, 8, 10, 5));
    }

    @Test
    void pageDownDoesNotOverflow() {
        assertEquals(MAX - 1, RowNavigation.target(SpecialKeyType.PAGE_DOWN, 5, MAX, MAX));
        assertEquals(MAX - 1, RowNavigation.target(SpecialKeyType.PAGE_DOWN, MAX - 3, MAX, MAX - 1));
        assertEquals(0, RowNavigation.target(SpecialKeyType.PAGE_UP, MAX - 1, MAX, MAX));
    }

    @Test
    void targetRejectsInvalidArguments() {
        assertEquals("type", assertThrows(NullPointerException.class,
                () -> RowNavigation.target(null, -1, 0, 0)).getMessage());
        assertIae("count must be positive: 0", () -> RowNavigation.target(SpecialKeyType.ENTER, -1, 0, 0));
        assertIae("selected out of range [0, 3): -1", () -> RowNavigation.target(SpecialKeyType.ENTER, -1, 3, 0));
        assertIae("selected out of range [0, 3): 3", () -> RowNavigation.target(SpecialKeyType.UP, 3, 3, 1));
        assertIae("page must be positive: 0", () -> RowNavigation.target(SpecialKeyType.ENTER, 0, 3, 0));
        assertIae("not a navigation key: ENTER", () -> RowNavigation.target(SpecialKeyType.ENTER, 0, 3, 1));
        assertIae("not a navigation key: LEFT", () -> RowNavigation.target(SpecialKeyType.LEFT, 0, 3, 1));
    }

    @Test
    void scrollTopZeroForEmptyOrZeroHeight() {
        assertEquals(0, RowNavigation.scrollTop(5, -1, 0, 3));
        assertEquals(0, RowNavigation.scrollTop(5, 7, 10, 0));
        assertEquals(0, RowNavigation.scrollTop(0, -1, 0, 0));
    }

    @Test
    void scrollTopFollowsSelectionDown() {
        assertEquals(3, RowNavigation.scrollTop(0, 5, 10, 3));
        assertEquals(7, RowNavigation.scrollTop(3, 9, 10, 3));
        assertEquals(0, RowNavigation.scrollTop(0, 2, 10, 3));
    }

    @Test
    void scrollTopFollowsSelectionUp() {
        assertEquals(2, RowNavigation.scrollTop(3, 2, 10, 3));
        assertEquals(0, RowNavigation.scrollTop(7, 0, 10, 3));
    }

    @Test
    void scrollTopIsSticky() {
        assertEquals(3, RowNavigation.scrollTop(3, 4, 10, 3));
        assertEquals(3, RowNavigation.scrollTop(3, 3, 10, 3));
        assertEquals(3, RowNavigation.scrollTop(3, 5, 10, 3));
    }

    @Test
    void scrollTopClampsToMaxTop() {
        assertEquals(1, RowNavigation.scrollTop(7, 3, 4, 3));
        assertEquals(0, RowNavigation.scrollTop(7, 9, 10, 10));
        assertEquals(0, RowNavigation.scrollTop(5, 2, 3, 10));
    }

    @Test
    void scrollTopWithoutSelectionOnlyClamps() {
        assertEquals(4, RowNavigation.scrollTop(4, -1, 10, 3));
        assertEquals(7, RowNavigation.scrollTop(9, -1, 10, 3));
    }

    @Test
    void scrollTopRejectsInvalidArguments() {
        assertIae("top must not be negative: -1", () -> RowNavigation.scrollTop(-1, -2, -3, -4));
        assertIae("count must not be negative: -3", () -> RowNavigation.scrollTop(0, -2, -3, -4));
        assertIae("height must not be negative: -4", () -> RowNavigation.scrollTop(0, -2, 3, -4));
        assertIae("selected out of range [-1, 3): -2", () -> RowNavigation.scrollTop(0, -2, 3, 1));
        assertIae("selected out of range [-1, 3): 3", () -> RowNavigation.scrollTop(0, 3, 3, 1));
        assertIae("selected out of range [-1, 0): 0", () -> RowNavigation.scrollTop(0, 0, 0, 1));
    }

    @Test
    void scrollTopNoOverflowNearMaxValue() {
        assertEquals(0, RowNavigation.scrollTop(MAX - 1, MAX - 1, MAX, MAX));
        assertEquals(1, RowNavigation.scrollTop(MAX - 1, MAX - 1, MAX, MAX - 1));
        assertEquals(MAX - 1, RowNavigation.scrollTop(MAX - 1, MAX - 1, MAX, 1));
        assertEquals(0, RowNavigation.scrollTop(MAX, 0, MAX, 2));
    }
}
