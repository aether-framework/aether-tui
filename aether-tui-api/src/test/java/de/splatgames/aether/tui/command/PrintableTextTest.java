package de.splatgames.aether.tui.command;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for PrintableText: which characters are written as escapes, and that the result never
 * holds one of them for any input.
 *
 * @author Erik Pförtner
 * @since 0.1.1
 */
class PrintableTextTest {

    @Test
    @DisplayName("text without a character to escape is returned as the same instance")
    void cleanTextIsReturnedUnchanged() {
        final String text = "add --name=W\u00F6rter \u6F22 \uD83D\uDE00 C:\\path %s ${x}";

        assertSame(text, PrintableText.escape(text));
        assertSame("", PrintableText.escape(""));
    }

    @Test
    @DisplayName("C0 controls, DEL and C1 controls become backslash-u escapes")
    void controlCharactersAreEscaped() {
        assertEquals("x\\u001B]0;title\\u0007", PrintableText.escape("x\u001B]0;title\u0007"));
        assertEquals("\\u0000\\u0009\\u000A\\u000D\\u007F", PrintableText.escape("\u0000\t\n\r\u007F"));
        assertEquals("--\\u009B31m", PrintableText.escape("--\u009B31m"));
        assertEquals("\\u0085", PrintableText.escape("\u0085"));
    }

    @Test
    @DisplayName("line and paragraph separators become escapes")
    void separatorsAreEscaped() {
        assertEquals("a\\u2028b\\u2029c", PrintableText.escape("a\u2028b\u2029c"));
    }

    @Test
    @DisplayName("every character that changes the direction of text becomes an escape")
    void directionControlsAreEscaped() {
        final int[] controls = {0x061C, 0x200E, 0x200F, 0x202A, 0x202B, 0x202C, 0x202D, 0x202E,
                0x2066, 0x2067, 0x2068, 0x2069};
        for (final int control : controls) {
            final String expected = String.format("\\u%04X", control);
            assertEquals("a" + expected + "b", PrintableText.escape("a" + Character.toString(control) + "b"),
                    Integer.toHexString(control));
        }
        assertSame("\u2065\u206A\u202F", PrintableText.escape("\u2065\u206A\u202F"));
    }

    @Test
    @DisplayName("unpaired surrogates become escapes, pairs are kept")
    void unpairedSurrogatesAreEscaped() {
        assertEquals("a\\uD800b", PrintableText.escape("a\uD800b"));
        assertEquals("\\uDC00", PrintableText.escape("\uDC00"));
        assertEquals("\\uD83D\uD83D\uDE00", PrintableText.escape("\uD83D\uD83D\uDE00"));
    }

    @Test
    @DisplayName("zero-width joiners and variation selectors of emoji are kept")
    void emojiFormatCharactersAreKept() {
        final String family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67";

        assertSame(family, PrintableText.escape(family));
        assertSame("\u2764\uFE0F", PrintableText.escape("\u2764\uFE0F"));
    }

    @Test
    @DisplayName("rejects null")
    void rejectsNull() {
        assertEquals("text", assertThrows(NullPointerException.class, () -> PrintableText.escape(null)).getMessage());
    }

    /**
     * Whether a code point is one the escape must remove, written independently of the
     * implementation as the list of the class description.
     */
    private static boolean mustNotRemain(final int codePoint) {
        return codePoint < 0x20 || (codePoint >= 0x7F && codePoint <= 0x9F)
                || codePoint == 0x2028 || codePoint == 0x2029
                || codePoint == 0x061C || codePoint == 0x200E || codePoint == 0x200F
                || (codePoint >= 0x202A && codePoint <= 0x202E) || (codePoint >= 0x2066 && codePoint <= 0x2069)
                || (codePoint >= 0xD800 && codePoint <= 0xDFFF);
    }

    /**
     * Checks the rules for one input: nothing to escape remains, nothing else is lost, and
     * escaping twice adds nothing.
     */
    private static void assertEscapeRules(@NotNull final String text, @NotNull final String context) {
        final String escaped = PrintableText.escape(text);

        escaped.codePoints().forEach(codePoint -> assertFalse(mustNotRemain(codePoint),
                context + ": U+" + Integer.toHexString(codePoint) + " remains"));
        assertSame(escaped, PrintableText.escape(escaped), context + ": escaping twice changed the text");
        final long kept = text.codePoints().filter(codePoint -> !mustNotRemain(codePoint)).count();
        final long escapes = text.codePoints().filter(PrintableTextTest::mustNotRemain).count();
        assertEquals(kept + 6 * escapes, escaped.codePoints().count(), context + ": length");
    }

    @Test
    @DisplayName("for random texts, nothing to escape remains and everything else is kept")
    void escapeRulesHoldForRandomTexts() {
        final int[] pool = {'a', ' ', '\\', 'u', 0x00, 0x1B, 0x07, '\n', '\r', '\t', 0x7F, 0x85, 0x9B, 0x9F, 0xA0,
                0x2028, 0x2029, 0x202E, 0x2066, 0x200D, 0xFE0F, 0x6F22, 0x1F600, 0xD800, 0xDC00};
        for (long seed = 1; seed <= 2_000; seed++) {
            final SplittableRandom random = new SplittableRandom(seed);
            final StringBuilder text = new StringBuilder();
            final int length = random.nextInt(40);
            for (int i = 0; i < length; i++) {
                text.appendCodePoint(pool[random.nextInt(pool.length)]);
            }
            assertEscapeRules(text.toString(), "seed " + seed);
        }
    }

    @FuzzTest(maxDuration = "30s")
    void escapeRulesHoldForAnyText(@NotNull final FuzzedDataProvider data) {
        assertEscapeRules(data.consumeRemainingAsString(), "fuzz");
    }
}
