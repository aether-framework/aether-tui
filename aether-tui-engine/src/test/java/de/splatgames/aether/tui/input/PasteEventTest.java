package de.splatgames.aether.tui.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests {@link PasteEvent}: the {@code null} check of its compact constructor and that the text is
 * stored exactly as given.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class PasteEventTest {

    @Test
    void nullRejected() {
        NullPointerException e = assertThrows(NullPointerException.class, () -> new PasteEvent(null));
        assertEquals("text", e.getMessage());
    }

    @Test
    void emptyAllowed() {
        assertEquals("", new PasteEvent("").text());
    }

    @Test
    void controlCharactersKept() {
        assertEquals("a\r\nb\t\u001B", new PasteEvent("a\r\nb\t\u001B").text());
    }
}
