package de.splatgames.aether.tui.core;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TerminalModesTest {

    /** Spells a sequence with {@code ~} standing for ESC, so expectations stay readable. */
    @NotNull
    static byte[] seq(@NotNull final String text) {
        return text.replace('~', '\u001B').getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    void enterSessionBytes() {
        assertArrayEquals(new byte[] {
                0x1B, '[', '?', '1', '0', '4', '9', 'h',
                0x1B, '[', '?', '2', '0', '0', '4', 'h',
                0x1B, '[', '?', '2', '5', 'l'}, TerminalModes.enterSession());
    }

    @Test
    void leaveSessionBytes() {
        assertArrayEquals(seq("~[?1003l~[?1002l~[?1000l~[?1006l~[?2004l~[0m~[?1049l~[?25h"),
                TerminalModes.leaveSession());
    }

    @Test
    void mouseOffBytes() {
        assertArrayEquals(seq("~[?1003l~[?1002l~[?1000l~[?1006l"), TerminalModes.mouse(MouseMode.OFF));
    }

    @Test
    void mouseButtonsBytes() {
        assertArrayEquals(seq("~[?1003l~[?1002l~[?1000l~[?1000h~[?1006h"), TerminalModes.mouse(MouseMode.BUTTONS));
    }

    @Test
    void mouseDragBytes() {
        assertArrayEquals(seq("~[?1003l~[?1002l~[?1000l~[?1002h~[?1006h"), TerminalModes.mouse(MouseMode.DRAG));
    }

    @Test
    void mouseAllMotionBytes() {
        assertArrayEquals(seq("~[?1003l~[?1002l~[?1000l~[?1003h~[?1006h"),
                TerminalModes.mouse(MouseMode.ALL_MOTION));
    }

    @Test
    void returnsFreshArrays() {
        byte[] enter = TerminalModes.enterSession();
        enter[0] = 'X';
        assertEquals(0x1B, TerminalModes.enterSession()[0]);
        assertNotSame(TerminalModes.leaveSession(), TerminalModes.leaveSession());
        byte[] leave = TerminalModes.leaveSession();
        leave[0] = 'X';
        assertEquals(0x1B, TerminalModes.leaveSession()[0]);
        byte[] mouse = TerminalModes.mouse(MouseMode.BUTTONS);
        mouse[0] = 'X';
        assertEquals(0x1B, TerminalModes.mouse(MouseMode.BUTTONS)[0]);
    }

    @Test
    void mouseRejectsNull() {
        NullPointerException e = assertThrows(NullPointerException.class, () -> TerminalModes.mouse(null));
        assertEquals("mode", e.getMessage());
    }
}
