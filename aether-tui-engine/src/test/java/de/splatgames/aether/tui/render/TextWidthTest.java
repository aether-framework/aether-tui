package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.List;
import org.junit.jupiter.api.DisplayName;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for TextWidth: the width rules for single code points, including the boundaries of the wide
 * table, and the measurement, sanitizing and segmentation of whole texts.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class TextWidthTest {

    @NotNull
    private static final String FLAG_DE = "\uD83C\uDDE9\uD83C\uDDEA";
    @NotNull
    private static final String FAMILY = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67";

    @Test
    void asciiIsOne() {
        assertEquals(1, TextWidth.ofCodePoint('a'));
        assertEquals(1, TextWidth.ofCodePoint(' '));
        assertEquals(1, TextWidth.ofCodePoint('~'));
        assertEquals(5, TextWidth.of("hello"));
    }

    @Test
    void controlAndSurrogateCodePointsAreOne() {
        assertEquals(1, TextWidth.ofCodePoint(0x00));
        assertEquals(1, TextWidth.ofCodePoint(0x1B));
        assertEquals(1, TextWidth.ofCodePoint(0x1F));
        assertEquals(1, TextWidth.ofCodePoint(0x7F));
        assertEquals(1, TextWidth.ofCodePoint(0x9F));
        assertEquals(1, TextWidth.ofCodePoint(0xD800));
        assertEquals(1, TextWidth.ofCodePoint(0xDFFF));
    }

    @Test
    void combiningMarkIsZero() {
        assertEquals(0, TextWidth.ofCodePoint(0x0301));
    }

    @Test
    void zeroWidthSpaceAndZwjAreZero() {
        assertEquals(0, TextWidth.ofCodePoint(0x200B));
        assertEquals(0, TextWidth.ofCodePoint(0x200D));
        assertEquals(0, TextWidth.ofCodePoint(0xFE0F));
    }

    @Test
    void softHyphenIsOne() {
        assertEquals(1, TextWidth.ofCodePoint(0x00AD));
    }

    @Test
    void prependedConcatenationMarksAreOne() {
        for (int codePoint = 0x0600; codePoint <= 0x0605; codePoint++) {
            assertEquals(1, TextWidth.ofCodePoint(codePoint), Integer.toHexString(codePoint));
        }
        assertEquals(1, TextWidth.ofCodePoint(0x06DD));
        assertEquals(1, TextWidth.ofCodePoint(0x070F));
        assertEquals(1, TextWidth.ofCodePoint(0x0890));
        assertEquals(1, TextWidth.ofCodePoint(0x0891));
        assertEquals(1, TextWidth.ofCodePoint(0x08E2));
        assertEquals(1, TextWidth.ofCodePoint(0x110BD));
        assertEquals(1, TextWidth.ofCodePoint(0x110CD));
    }

    @Test
    void hangulJungseongIsZero() {
        assertEquals(0, TextWidth.ofCodePoint(0x1160));
        assertEquals(0, TextWidth.ofCodePoint(0x11FF));
        assertEquals(0, TextWidth.ofCodePoint(0xD7B0));
        assertEquals(0, TextWidth.ofCodePoint(0xD7FF));
    }

    @Test
    void hangulLeadIsTwo() {
        assertEquals(2, TextWidth.ofCodePoint(0x1100));
    }

    @Test
    void cjkIsTwo() {
        assertEquals(2, TextWidth.ofCodePoint(0x6F22));
        assertEquals(2, TextWidth.ofCodePoint(0xAC00));
    }

    @Test
    void fullwidthFormsTwo() {
        assertEquals(2, TextWidth.ofCodePoint(0xFF01));
        assertEquals(2, TextWidth.ofCodePoint(0xFF60));
        assertEquals(1, TextWidth.ofCodePoint(0xFF61));
    }

    @Test
    void tableBoundaries() {
        assertEquals(1, TextWidth.ofCodePoint(0x10FF));
        assertEquals(2, TextWidth.ofCodePoint(0x115F));
        assertEquals(0, TextWidth.ofCodePoint(0x1160));
        assertEquals(2, TextWidth.ofCodePoint(0x3029));
        assertEquals(0, TextWidth.ofCodePoint(0x302A));
        assertEquals(2, TextWidth.ofCodePoint(0x303E));
        assertEquals(1, TextWidth.ofCodePoint(0x303F));
        assertEquals(2, TextWidth.ofCodePoint(0xA48C));
        assertEquals(1, TextWidth.ofCodePoint(0xA48D));
        assertEquals(2, TextWidth.ofCodePoint(0x3134A));
        assertEquals(1, TextWidth.ofCodePoint(0x3134B));
    }

    @Test
    void emojiIsTwo() {
        assertEquals(2, TextWidth.ofCodePoint(0x1F600));
    }

    @Test
    void newerEmojiPresentationIsTwo() {
        assertEquals(2, TextWidth.ofCodePoint(0x1FA75));
    }

    @Test
    void regionalIndicatorIsOne() {
        assertEquals(1, TextWidth.ofCodePoint(0x1F1E6));
        assertEquals(1, TextWidth.ofCodePoint(0x1F1FF));
    }

    @Test
    void ambiguousIsOne() {
        assertEquals(1, TextWidth.ofCodePoint(0x2500));
    }

    @Test
    void privateUseAndUnassignedAreOne() {
        assertEquals(1, TextWidth.ofCodePoint(0xE000));
        assertEquals(1, TextWidth.ofCodePoint(0x10FFFF));
    }

    @Test
    void invalidCodePointRejected() {
        assertThrows(IllegalArgumentException.class, () -> TextWidth.ofCodePoint(-1));
        assertThrows(IllegalArgumentException.class, () -> TextWidth.ofCodePoint(0x110000));
    }

    @SuppressWarnings("UnnecessaryStringBuilder")
    @Test
    void ofSumsClusters() {
        assertEquals(1, TextWidth.of("e\u0301"));
        assertEquals(2, TextWidth.of(FLAG_DE));
        assertEquals(2, TextWidth.of(FAMILY));
        assertEquals(1, TextWidth.of("\u2764\uFE0F"));
        assertEquals(4, TextWidth.of("\u6F22\u5B57"));
        assertEquals(0, TextWidth.of(""));
        assertEquals(2, TextWidth.of("\r\n"));
        assertEquals(2, TextWidth.of("\u0301ab"));
        assertEquals(3, TextWidth.of("a\uD800b"));
        assertEquals(4, TextWidth.of(new StringBuilder("ab").append("\uFF01")));
    }

    @Test
    void ofRejectsNull() {
        assertThrows(NullPointerException.class, () -> TextWidth.of(null));
    }

    @Test
    void clustersSanitizesBeforeSegmenting() {
        assertEquals(List.of("\uFFFD", "\uFFFD"), TextWidth.clusters("\r\n"));
        assertEquals(List.of("a", "\uFFFD", "b"), TextWidth.clusters("a\uD800b"));
        assertEquals(List.of("\uFFFD", "[", "3", "1", "m"), TextWidth.clusters("\u001B[31m"));
    }

    @Test
    void clustersGroupsGraphemes() {
        assertEquals(List.of(), TextWidth.clusters(""));
        assertEquals(List.of("a", "b", "c"), TextWidth.clusters("abc"));
        assertEquals(List.of("e\u0301", "x"), TextWidth.clusters("e\u0301x"));
        assertEquals(List.of(FLAG_DE), TextWidth.clusters(FLAG_DE));
        assertEquals(List.of(FAMILY), TextWidth.clusters(FAMILY));
        assertEquals(List.of("\u0301", "a"), TextWidth.clusters("\u0301a"));
    }

    @Test
    void sanitizeReturnsSameStringWhenClean() {
        String clean = "\u6F22 ok";
        assertSame(clean, TextWidth.sanitize(clean));
        assertEquals("\uFFFDa\uFFFD", TextWidth.sanitize("\ta\uDC00"));
        assertEquals("\uD83D\uDE00", TextWidth.sanitize("\uD83D\uDE00"));
        assertEquals("\uFFFD\uFFFD", TextWidth.sanitize("\uDE00\uD83D"));
    }

    @Test
    void clusterWidthCapsAtTwo() {
        assertEquals(2, TextWidth.clusterWidth(FAMILY));
        assertEquals(0, TextWidth.clusterWidth("\u0301"));
        assertEquals(2, TextWidth.clusterWidth("\u1100\u1161\u11A8"));
    }

    @Test
    @DisplayName("sanitize replaces U+2028 and U+2029 with U+FFFD like a control character")
    void sanitizeReplacesLineAndParagraphSeparators() {
        assertEquals("a\uFFFDb\uFFFDc", TextWidth.sanitize("a\u2028b\u2029c"));
        assertEquals(List.of("a", "\uFFFD", "b"), TextWidth.clusters("a\u2028b"));
    }

    @Test
    @DisplayName("U+2028 and U+2029 are one column each, the width of the replacement character")
    void lineAndParagraphSeparatorsAreOneColumn() {
        assertEquals(1, TextWidth.ofCodePoint(0x2028));
        assertEquals(1, TextWidth.ofCodePoint(0x2029));
        assertEquals(4, TextWidth.of("a\u2028\u2029b"));
    }

    @Test
    @DisplayName("a cluster of 40000 combining marks is cut to its first 32 code points")
    void overLongClusterIsCutToTheLimit() {
        final String text = "a" + "\u0301".repeat(40_000) + "b";

        final List<String> clusters = TextWidth.clusters(text);

        assertEquals(List.of("a" + "\u0301".repeat(31), "b"), clusters);
        assertEquals(2, TextWidth.of(text));
    }

    @Test
    @DisplayName("a chain of 40000 virama conjuncts is cut to its first 32 code points")
    void overLongConjunctChainIsCut() {
        final String text = "\u0915" + "\u094D\u0915".repeat(40_000);

        final List<String> clusters = TextWidth.clusters(text);

        assertEquals(1, clusters.size(), "the chain is one cluster");
        assertEquals("\u0915" + "\u094D\u0915".repeat(15) + "\u094D", clusters.getFirst());
        assertEquals(2, TextWidth.of(text));
    }

    @Test
    @DisplayName("a cluster of exactly 32 code points is kept whole")
    void clusterAtTheLimitIsKept() {
        final String cluster = "a" + "\u0301".repeat(31);

        assertEquals(List.of(cluster), TextWidth.clusters(cluster));
    }

    @Test
    @DisplayName("only the kept code points of a cluster count for its width")
    void widthCountsOnlyTheKeptCodePoints() {
        // The spacing mark U+093E joins the cluster after any number of marks, as code point 33.
        final String cluster = "a" + "\u0301".repeat(31) + "\u093E";

        assertEquals(1, TextWidth.clusterWidth(cluster));
        assertEquals(1, TextWidth.of(cluster));
        assertEquals(2, TextWidth.of("a" + "\u0301".repeat(30) + "\u093E"));
    }
}
