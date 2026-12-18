package de.splatgames.aether.tui.input;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link Utf8Decoder}: byte-wise decoding with its three status values, the boundary lead
 * bytes that reject overlong encodings, surrogates and values above {@code U+10FFFF}, and the
 * whole-buffer {@link Utf8Decoder#decode(byte[], int, int)} against the WHATWG decoding table.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class Utf8DecoderTest {

    @Contract(value = "_ -> new", pure = true)
    @NotNull
    private static byte[] bytes(@NotNull final int... values) {
        byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    @Contract(pure = true)
    @NotNull
    private static String decode(@NotNull final int... values) {
        byte[] b = bytes(values);
        return Utf8Decoder.decode(b, 0, b.length);
    }

    @Test
    void asciiPassesThrough() {
        Utf8Decoder decoder = new Utf8Decoder();
        assertEquals(0x00, decoder.accept(0x00));
        assertEquals(0x41, decoder.accept(0x41));
        assertEquals(0x1B, decoder.accept(0x1B));
        assertEquals(0x7F, decoder.accept(0x7F));
        assertFalse(decoder.isIncomplete());
    }

    @Test
    void twoThreeFourByteSequences() {
        Utf8Decoder decoder = new Utf8Decoder();
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xC3));
        assertTrue(decoder.isIncomplete());
        assertEquals(0xE4, decoder.accept(0xA4));
        assertFalse(decoder.isIncomplete());

        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xE2));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0x82));
        assertEquals(0x20AC, decoder.accept(0xAC));

        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xF0));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0x9F));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0x98));
        assertEquals(0x1F600, decoder.accept(0x80));

        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xC2));
        assertEquals(0x80, decoder.accept(0x80));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xF4));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0x8F));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xBF));
        assertEquals(0x10FFFF, decoder.accept(0xBF));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xEF));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xBF));
        assertEquals(0xFFFF, decoder.accept(0xBF));
    }

    @Test
    void boundaryBytesOfE0EdF0F4() {
        assertRestoreAfter(0xE0, 0x9F);
        assertRestoreAfter(0xED, 0xA0);
        assertRestoreAfter(0xF0, 0x8F);
        assertRestoreAfter(0xF4, 0x90);

        Utf8Decoder decoder = new Utf8Decoder();
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xE0));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xA0));
        assertEquals(0x800, decoder.accept(0x80));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xED));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0x9F));
        assertEquals(0xD7FF, decoder.accept(0xBF));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xF0));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0x90));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0x80));
        assertEquals(0x10000, decoder.accept(0x80));
    }

    /**
     * Asserts that {@code second} breaks the character started by {@code lead}: a fresh decoder
     * reports {@link Utf8Decoder#INCOMPLETE} for the lead byte, {@link Utf8Decoder#ERROR_RESTORE}
     * for the second byte, and has no pending character afterwards.
     *
     * @param lead   the lead byte, an unsigned value
     * @param second the continuation byte outside the range {@code lead} allows, an unsigned value
     */
    private static void assertRestoreAfter(@Range(from = 0, to = 0xFF) final int lead,
                                           @Range(from = 0, to = 0xFF) final int second) {
        Utf8Decoder decoder = new Utf8Decoder();
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(lead));
        assertEquals(Utf8Decoder.ERROR_RESTORE, decoder.accept(second),
                Integer.toHexString(lead) + " " + Integer.toHexString(second));
        assertFalse(decoder.isIncomplete());
    }

    @Test
    void invalidLeadBytes() {
        Utf8Decoder decoder = new Utf8Decoder();
        for (int lead : new int[] {0x80, 0xBF, 0xC0, 0xC1, 0xF5, 0xFF}) {
            assertEquals(Utf8Decoder.ERROR, decoder.accept(lead), Integer.toHexString(lead));
            assertFalse(decoder.isIncomplete());
        }
    }

    @Test
    void restoreDoesNotConsume() {
        Utf8Decoder decoder = new Utf8Decoder();
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xC3));
        assertEquals(Utf8Decoder.ERROR_RESTORE, decoder.accept(0x41));
        assertEquals(0x41, decoder.accept(0x41));

        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xE2));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0x82));
        assertEquals(Utf8Decoder.ERROR_RESTORE, decoder.accept(0xC3));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xC3));
        assertEquals(0xE4, decoder.accept(0xA4));
    }

    @Test
    void decodeMatchesWhatwgTable() {
        assertEquals("\uFFFDA", decode(0xC3, 0x41));
        assertEquals("\uFFFD\uFFFD\uFFFD", decode(0xED, 0xA0, 0x80));
        assertEquals("\uFFFD", decode(0xF5));
        assertEquals("\uFFFD\uFFFD", decode(0xC0, 0x80));
        assertEquals("\uFFFD\u001B[A", decode(0xC3, 0x1B, 0x5B, 0x41));
        assertEquals("\uFFFD\uFFFD\uFFFD", decode(0xE0, 0x80, 0x80));
        assertEquals("\uFFFDA", decode(0xE0, 0xA0, 0x41));
        assertEquals("\uFFFD\uFFFD\uFFFD\uFFFD", decode(0xF4, 0x90, 0x80, 0x80));
        assertEquals("\uFFFDA", decode(0xF0, 0x9F, 0x98, 0x41));
        assertEquals("\uFFFD\u00E4", decode(0xC3, 0xC3, 0xA4));
        assertEquals("\uFFFD", decode(0xE2, 0x82));
        assertEquals("\uFFFF", decode(0xEF, 0xBF, 0xBF));
        assertEquals("a\u00E4\u20AC\uD83D\uDE00", decode(0x61, 0xC3, 0xA4, 0xE2, 0x82, 0xAC, 0xF0, 0x9F, 0x98, 0x80));
        assertEquals("", decode());
    }

    @Test
    void decodeRange() {
        byte[] b = bytes(0xFF, 0x68, 0xC3, 0xA4, 0xFF);
        assertEquals("h\u00E4", Utf8Decoder.decode(b, 1, 3));
        assertEquals("", Utf8Decoder.decode(b, 5, 0));
        assertEquals("h\uFFFD", Utf8Decoder.decode(b, 1, 2));
        assertThrows(NullPointerException.class, () -> Utf8Decoder.decode(null, 0, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8Decoder.decode(b, -1, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8Decoder.decode(b, 0, -1));
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8Decoder.decode(b, 3, 3));
    }

    @Test
    void resetClearsIncomplete() {
        Utf8Decoder decoder = new Utf8Decoder();
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xF0));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0x9F));
        assertTrue(decoder.isIncomplete());
        decoder.reset();
        assertFalse(decoder.isIncomplete());
        assertEquals(0x41, decoder.accept(0x41));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xE0));
        decoder.reset();
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0xE2));
        assertEquals(Utf8Decoder.INCOMPLETE, decoder.accept(0x82));
        assertEquals(0x20AC, decoder.accept(0xAC));
    }

    @Test
    void acceptRejectsOutOfRangeInt() {
        Utf8Decoder decoder = new Utf8Decoder();
        assertThrows(IllegalArgumentException.class, () -> decoder.accept(-1));
        assertThrows(IllegalArgumentException.class, () -> decoder.accept(256));
        assertThrows(IllegalArgumentException.class, () -> decoder.accept((byte) 0x9B));
    }
}
