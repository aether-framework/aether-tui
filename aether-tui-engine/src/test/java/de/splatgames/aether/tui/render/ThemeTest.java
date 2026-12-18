package de.splatgames.aether.tui.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for Theme: the values of the built-in themes, the derived base style and the null checks of
 * the components.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class ThemeTest {

    @Test
    void darkAndLightHaveDocumentedValues() {
        Theme dark = Theme.dark();
        assertEquals(Color.rgb(0x1E, 0x1E, 0x1E), dark.background());
        assertEquals(Color.rgb(0xDC, 0xDC, 0xDC), dark.foreground());
        assertEquals(Color.rgb(0x61, 0xAF, 0xEF), dark.accent());
        assertEquals(Color.rgb(0xE0, 0x6C, 0x75), dark.error());
        assertEquals(Color.rgb(0x98, 0xC3, 0x79), dark.success());

        Theme light = Theme.light();
        assertEquals(Color.rgb(0xFA, 0xFA, 0xFA), light.background());
        assertEquals(Color.rgb(0x38, 0x3A, 0x42), light.foreground());
        assertEquals(Color.rgb(0x40, 0x78, 0xF2), light.accent());
        assertEquals(Color.rgb(0xE4, 0x56, 0x49), light.error());
        assertEquals(Color.rgb(0x50, 0xA1, 0x4F), light.success());

        assertEquals(Theme.dark(), Theme.dark());
    }

    @Test
    void baseStyleUsesForegroundAndBackground() {
        Theme theme = new Theme(Color.indexed(0), Color.indexed(7), Color.indexed(4), Color.indexed(1),
                Color.indexed(2));
        assertEquals(new Style(Color.indexed(7), Color.indexed(0), false, false, false, false, false, false),
                theme.baseStyle());
    }

    @Test
    void nullComponentRejected() {
        Color c = Color.DEFAULT;
        assertEquals("background",
                assertThrows(NullPointerException.class, () -> new Theme(null, c, c, c, c)).getMessage());
        assertEquals("foreground",
                assertThrows(NullPointerException.class, () -> new Theme(c, null, c, c, c)).getMessage());
        assertEquals("accent",
                assertThrows(NullPointerException.class, () -> new Theme(c, c, null, c, c)).getMessage());
        assertEquals("error",
                assertThrows(NullPointerException.class, () -> new Theme(c, c, c, null, c)).getMessage());
        assertEquals("success",
                assertThrows(NullPointerException.class, () -> new Theme(c, c, c, c, null)).getMessage());
    }
}
