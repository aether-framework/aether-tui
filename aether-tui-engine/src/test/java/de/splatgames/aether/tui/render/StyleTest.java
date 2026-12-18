package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for Style: the DEFAULT constant, the factory, every wither and the null checks of the
 * colors.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class StyleTest {

    @NotNull
    private static final Style BASE = new Style(Color.indexed(1), Color.indexed(2),
            false, false, false, false, false, false);

    @Test
    void defaultHasDefaultColorsAndNoAttributes() {
        assertEquals(new Style(Color.DEFAULT, Color.DEFAULT, false, false, false, false, false, false),
                Style.DEFAULT);
    }

    @Test
    void withForegroundChangesOnlyForeground() {
        assertEquals(new Style(Color.indexed(9), Color.indexed(2), false, false, false, false, false, false),
                BASE.withForeground(Color.indexed(9)));
    }

    @Test
    void withBackgroundChangesOnlyBackground() {
        assertEquals(new Style(Color.indexed(1), Color.indexed(9), false, false, false, false, false, false),
                BASE.withBackground(Color.indexed(9)));
    }

    @Test
    void withBoldChangesOnlyBold() {
        assertEquals(new Style(Color.indexed(1), Color.indexed(2), true, false, false, false, false, false),
                BASE.withBold(true));
        assertEquals(BASE, BASE.withBold(true).withBold(false));
    }

    @Test
    void withDimChangesOnlyDim() {
        assertEquals(new Style(Color.indexed(1), Color.indexed(2), false, true, false, false, false, false),
                BASE.withDim(true));
    }

    @Test
    void withItalicChangesOnlyItalic() {
        assertEquals(new Style(Color.indexed(1), Color.indexed(2), false, false, true, false, false, false),
                BASE.withItalic(true));
    }

    @Test
    void withUnderlineChangesOnlyUnderline() {
        assertEquals(new Style(Color.indexed(1), Color.indexed(2), false, false, false, true, false, false),
                BASE.withUnderline(true));
    }

    @Test
    void withReverseChangesOnlyReverse() {
        assertEquals(new Style(Color.indexed(1), Color.indexed(2), false, false, false, false, true, false),
                BASE.withReverse(true));
    }

    @Test
    void withStrikethroughChangesOnlyStrikethrough() {
        assertEquals(new Style(Color.indexed(1), Color.indexed(2), false, false, false, false, false, true),
                BASE.withStrikethrough(true));
    }

    @Test
    void nullColorsRejected() {
        NullPointerException fg = assertThrows(NullPointerException.class,
                () -> new Style(null, Color.DEFAULT, false, false, false, false, false, false));
        assertEquals("foreground", fg.getMessage());
        NullPointerException bg = assertThrows(NullPointerException.class,
                () -> new Style(Color.DEFAULT, null, false, false, false, false, false, false));
        assertEquals("background", bg.getMessage());
        assertThrows(NullPointerException.class, () -> Style.DEFAULT.withForeground(null));
        assertThrows(NullPointerException.class, () -> Style.DEFAULT.withBackground(null));
        assertThrows(NullPointerException.class, () -> Style.of(null, Color.DEFAULT));
        assertThrows(NullPointerException.class, () -> Style.of(Color.DEFAULT, null));
    }

    @Test
    void ofSetsColorsOnly() {
        assertEquals(new Style(Color.hex(0x112233), Color.indexed(200), false, false, false, false, false, false),
                Style.of(Color.hex(0x112233), Color.indexed(200)));
    }
}
