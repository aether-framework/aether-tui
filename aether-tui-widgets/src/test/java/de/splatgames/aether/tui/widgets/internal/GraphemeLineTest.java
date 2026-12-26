package de.splatgames.aether.tui.widgets.internal;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import de.splatgames.aether.tui.render.TextWidth;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers sanitizing, segmentation, measurement and the position searches of {@link GraphemeLine}.
 * Non-ASCII text is built from code points so that every test input is visible in the source.
 */
class GraphemeLineTest {

    private static final int ZWJ = 0x200D;
    private static final int ZWSP = 0x200B;
    private static final int ACUTE = 0x0301;
    private static final int HAN = 0x6F22;
    private static final int ZI = 0x5B57;
    private static final int GRINNING = 0x1F600;

    @NotNull
    private static String str(@NotNull final int... codePoints) {
        StringBuilder builder = new StringBuilder();
        for (int codePoint : codePoints) {
            builder.appendCodePoint(codePoint);
        }
        return builder.toString();
    }

    @NotNull
    private static int[] starts(@NotNull final GraphemeLine line) {
        int[] result = new int[line.clusterCount() + 1];
        for (int k = 0; k <= line.clusterCount(); k++) {
            result[k] = line.start(k);
        }
        return result;
    }

    @NotNull
    private static int[] columns(@NotNull final GraphemeLine line) {
        int[] result = new int[line.clusterCount() + 1];
        for (int k = 0; k <= line.clusterCount(); k++) {
            result[k] = line.column(k);
        }
        return result;
    }

    private static void assertIae(@NotNull final String message, @NotNull final Executable call) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, call);
        assertEquals(message, e.getMessage());
    }

    @Test
    void sanitizeReturnsPrintableTextUnchanged() {
        String text = "hello, world " + str(HAN, 0xE9);
        assertSame(text, GraphemeLine.sanitize(text));
    }

    @Test
    @SuppressWarnings("UnnecessaryStringBuilder")
    void sanitizeAcceptsAnyCharSequence() {
        assertEquals("a b", GraphemeLine.sanitize(new StringBuilder("a\tb")));
    }

    @Test
    void sanitizeEmpty() {
        assertEquals("", GraphemeLine.sanitize(""));
    }

    @Test
    void sanitizeCrLfBecomesOneSpace() {
        assertEquals("a b", GraphemeLine.sanitize("a\r\nb"));
        assertEquals("  ", GraphemeLine.sanitize("\r\r\n"));
        assertEquals("  ", GraphemeLine.sanitize("\n\r"));
        assertEquals("x ", GraphemeLine.sanitize("x\r\n"));
    }

    @Test
    void sanitizeLoneCrLfNelLineAndParagraphSeparatorBecomeSpaces() {
        assertEquals("a b c d e f", GraphemeLine.sanitize("a\rb\nc\205d" + str(0x2028) + "e" + str(0x2029) + "f"));
        assertEquals(" ", GraphemeLine.sanitize("\r"));
    }

    @Test
    void sanitizeTabBecomesSpace() {
        assertEquals("a b  c", GraphemeLine.sanitize("a\tb\t\tc"));
    }

    @Test
    void sanitizeRemovesEscDelAndC1Controls() {
        assertEquals("abcdef", GraphemeLine.sanitize("a\033b\177c\200d\237e\000f"));
        assertEquals("[31mred", GraphemeLine.sanitize("\033[31mred"));
        assertEquals("", GraphemeLine.sanitize("\033\177"));
    }

    @Test
    void sanitizeReplacesUnpairedSurrogatesKeepsPairs() {
        String pair = str(GRINNING);
        String input = "a" + (char) 0xD800 + "b" + (char) 0xDC00 + "c" + pair + "x" + (char) 0xD83D;
        assertEquals("a" + str(0xFFFD) + "b" + str(0xFFFD) + "c" + pair + "x" + str(0xFFFD),
                GraphemeLine.sanitize(input));
    }

    @Test
    void sanitizeKeepsZwjAndVariationSelectors() {
        String text = str(0x2764, 0xFE0F, 0x1F468, ZWJ, 0x1F469, 0xAD);
        assertEquals(text, GraphemeLine.sanitize(text));
    }

    @Test
    void sanitizeRejectsNull() {
        NullPointerException e = assertThrows(NullPointerException.class, () -> GraphemeLine.sanitize(null));
        assertEquals("text", e.getMessage());
    }

    @Test
    void ofEmptyHasNoClustersAndEndPositionZero() {
        GraphemeLine line = GraphemeLine.of("");
        assertEquals("", line.text());
        assertEquals(0, line.clusterCount());
        assertEquals(0, line.start(0));
        assertEquals(0, line.column(0));
        assertEquals(0, line.totalWidth());
        assertEquals(0, line.floorCluster(0));
        assertEquals(0, line.ceilCluster(0));
        assertEquals(0, line.ceilColumn(0));
        assertEquals(0, line.ceilColumn(3));
    }

    @Test
    void ofAsciiUsesOneClusterPerChar() {
        GraphemeLine line = GraphemeLine.of("a b~");
        assertEquals(4, line.clusterCount());
        assertArrayEquals(new int[] {0, 1, 2, 3, 4}, starts(line));
        assertArrayEquals(new int[] {0, 1, 2, 3, 4}, columns(line));
        assertEquals("b", line.cluster(2));
        assertEquals(1, line.width(3));
        assertEquals(4, line.totalWidth());
    }

    @Test
    void ofCombiningMarkJoinsBaseCharacter() {
        GraphemeLine line = GraphemeLine.of(str('e', ACUTE, 'x'));
        assertEquals(2, line.clusterCount());
        assertArrayEquals(new int[] {0, 2, 3}, starts(line));
        assertArrayEquals(new int[] {0, 1, 2}, columns(line));
        assertEquals(str('e', ACUTE), line.cluster(0));
        assertEquals(1, line.width(0));
    }

    @Test
    void ofLoneCombiningMarkIsZeroWidthCluster() {
        GraphemeLine line = GraphemeLine.of(str(ACUTE, 'a', 'b', 'c'));
        assertEquals(4, line.clusterCount());
        assertArrayEquals(new int[] {0, 1, 2, 3, 4}, starts(line));
        assertArrayEquals(new int[] {0, 0, 1, 2, 3}, columns(line));
        assertEquals(0, line.width(0));
        assertEquals(3, line.totalWidth());
    }

    @Test
    void ofFlagsPairFromStartOfRun() {
        GraphemeLine line = GraphemeLine.of(str(0x1F1E6, 0x1F1E6, 0x1F1E6, 0x1F1E6, 0x1F1E6));
        assertEquals(3, line.clusterCount());
        assertArrayEquals(new int[] {0, 4, 8, 10}, starts(line));
        assertArrayEquals(new int[] {0, 2, 4, 5}, columns(line));
        assertEquals(str(0x1F1E6), line.cluster(2));
    }

    @Test
    void ofZwjFamilyIsOneWideCluster() {
        String family = str(0x1F468, ZWJ, 0x1F469, ZWJ, 0x1F467);
        GraphemeLine line = GraphemeLine.of(family);
        assertEquals(1, line.clusterCount());
        assertArrayEquals(new int[] {0, 8}, starts(line));
        assertEquals(2, line.width(0));
        assertEquals(family, line.cluster(0));
    }

    @Test
    void ofCrLfFreeWideAndNarrowColumnsAccumulate() {
        GraphemeLine line = GraphemeLine.of(str('a', HAN, 'b', ZI));
        assertArrayEquals(new int[] {0, 1, 2, 3, 4}, starts(line));
        assertArrayEquals(new int[] {0, 1, 3, 4, 6}, columns(line));
        assertEquals(6, line.totalWidth());
    }

    @Test
    void ofColumnsMatchTextWidthOfWholeText() {
        String text = str('e', ACUTE, HAN, 0x1F1E9, 0x1F1EA, 0x1F1EB, 0x1F468, ZWJ, 0x1F469, ZWJ, 0x1F467, 'x',
                0x2764, 0xFE0F, 0x0915, 0x094D, 0x0937, ZWSP, 'z');
        GraphemeLine line = GraphemeLine.of(text);
        assertEquals(10, line.clusterCount());
        int[] widths = new int[line.clusterCount()];
        for (int k = 0; k < widths.length; k++) {
            widths[k] = line.width(k);
            assertEquals(TextWidth.of(line.cluster(k)), widths[k]);
        }
        assertArrayEquals(new int[] {1, 2, 2, 1, 2, 1, 1, 2, 0, 1}, widths);
        assertArrayEquals(new int[] {0, 2, 3, 7, 9, 17, 18, 20, 23, 24, 25}, starts(line));
        assertEquals(13, line.totalWidth());
        assertEquals(TextWidth.of(text), line.totalWidth());
    }

    @Test
    void ofRejectsControlCharacterWithIndex() {
        assertIae("text contains a control character or unpaired surrogate at index 2", () -> GraphemeLine.of("ab\n"));
        assertIae("text contains a control character or unpaired surrogate at index 0", () -> GraphemeLine.of("\033"));
        assertIae("text contains a control character or unpaired surrogate at index 0", () -> GraphemeLine.of("\205"));
        assertIae("text contains a control character or unpaired surrogate at index 3",
                () -> GraphemeLine.of(str(HAN, GRINNING) + "\t"));
    }

    @Test
    void ofRejectsUnpairedSurrogate() {
        assertIae("text contains a control character or unpaired surrogate at index 1",
                () -> GraphemeLine.of("a" + (char) 0xDC00));
        assertIae("text contains a control character or unpaired surrogate at index 0",
                () -> GraphemeLine.of((char) 0xD800 + "b"));
    }

    @Test
    void ofAcceptsLineSeparator() {
        String text = str('a', 0x2028, 'b');
        GraphemeLine line = GraphemeLine.of(text);
        assertEquals(text, line.text());
        assertEquals(TextWidth.of(text), line.totalWidth());
    }

    @Test
    void ofRejectsNull() {
        NullPointerException e = assertThrows(NullPointerException.class, () -> GraphemeLine.of(null));
        assertEquals("text", e.getMessage());
    }

    @Test
    void startAndColumnAcceptEndPosition() {
        GraphemeLine line = GraphemeLine.of(str('a', HAN));
        assertEquals(2, line.start(2));
        assertEquals(3, line.column(2));
        assertEquals(3, line.totalWidth());
    }

    @Test
    void startRejectsBeyondEnd() {
        GraphemeLine line = GraphemeLine.of("ab");
        assertThrows(IndexOutOfBoundsException.class, () -> line.start(3));
        assertThrows(IndexOutOfBoundsException.class, () -> line.start(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> line.column(3));
        assertThrows(IndexOutOfBoundsException.class, () -> line.column(-1));
    }

    @Test
    void widthRejectsEndPosition() {
        GraphemeLine line = GraphemeLine.of("ab");
        assertThrows(IndexOutOfBoundsException.class, () -> line.width(2));
        assertThrows(IndexOutOfBoundsException.class, () -> line.cluster(2));
        assertThrows(IndexOutOfBoundsException.class, () -> line.isWhitespace(2));
        assertThrows(IndexOutOfBoundsException.class, () -> GraphemeLine.of("").width(0));
    }

    @Test
    void clusterRejectsNegative() {
        GraphemeLine line = GraphemeLine.of("ab");
        assertThrows(IndexOutOfBoundsException.class, () -> line.cluster(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> line.width(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> line.isWhitespace(-1));
    }

    @Test
    void floorClusterInsideSurrogatePair() {
        GraphemeLine line = GraphemeLine.of(str(GRINNING, 'x'));
        assertEquals(0, line.floorCluster(1));
    }

    @Test
    void ceilClusterInsideSurrogatePair() {
        GraphemeLine line = GraphemeLine.of(str(GRINNING, 'x'));
        assertEquals(1, line.ceilCluster(1));
    }

    @Test
    void floorAndCeilAtBoundaryAreEqual() {
        GraphemeLine line = GraphemeLine.of(str(GRINNING, 'x'));
        assertEquals(0, line.floorCluster(0));
        assertEquals(0, line.ceilCluster(0));
        assertEquals(1, line.floorCluster(2));
        assertEquals(1, line.ceilCluster(2));
        assertEquals(2, line.floorCluster(3));
        assertEquals(2, line.ceilCluster(3));
    }

    @Test
    void floorAndCeilInsideLongCluster() {
        GraphemeLine line = GraphemeLine.of(str('a', 0x1F468, ZWJ, 0x1F469, ZWJ, 0x1F467, 'b'));
        assertEquals(1, line.floorCluster(5));
        assertEquals(2, line.ceilCluster(5));
        assertEquals(1, line.floorCluster(8));
        assertEquals(2, line.ceilCluster(9));
    }

    @Test
    void floorClusterRejectsIndexBeyondLength() {
        GraphemeLine line = GraphemeLine.of("ab");
        assertThrows(IndexOutOfBoundsException.class, () -> line.floorCluster(3));
        assertThrows(IndexOutOfBoundsException.class, () -> line.floorCluster(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> line.ceilCluster(3));
        assertThrows(IndexOutOfBoundsException.class, () -> line.ceilCluster(-1));
    }

    @Test
    void ceilColumnInsideWideClusterReturnsNext() {
        GraphemeLine line = GraphemeLine.of(str(HAN, ZI, 'x'));
        assertEquals(0, line.ceilColumn(0));
        assertEquals(1, line.ceilColumn(1));
        assertEquals(1, line.ceilColumn(2));
        assertEquals(2, line.ceilColumn(3));
        assertEquals(2, line.ceilColumn(4));
        assertEquals(3, line.ceilColumn(5));
    }

    @Test
    void ceilColumnBeyondTotalReturnsCount() {
        GraphemeLine line = GraphemeLine.of(str(HAN, ZI, 'x'));
        assertEquals(3, line.ceilColumn(6));
        assertEquals(3, line.ceilColumn(Integer.MAX_VALUE));
    }

    @Test
    void ceilColumnWithZeroWidthClusterReturnsSmallest() {
        GraphemeLine line = GraphemeLine.of(str('a', ZWSP, ZWSP, 'b'));
        assertArrayEquals(new int[] {0, 1, 1, 1, 2}, columns(line));
        assertEquals(1, line.ceilColumn(1));
        assertEquals(4, line.ceilColumn(2));
        GraphemeLine leading = GraphemeLine.of(str(ACUTE, 'a'));
        assertEquals(0, leading.ceilColumn(0));
        assertEquals(2, leading.ceilColumn(1));
    }

    @Test
    void ceilColumnRejectsNegative() {
        GraphemeLine line = GraphemeLine.of("ab");
        assertIae("column must not be negative: -1", () -> line.ceilColumn(-1));
    }

    @Test
    void isWhitespaceSpaceTabFreeNbspIdeographicSpace() {
        GraphemeLine line = GraphemeLine.of(str('a', ' ', 'b', 0xA0, 'c', 0x3000, 'd'));
        assertTrue(line.isWhitespace(1));
        assertTrue(line.isWhitespace(3));
        assertTrue(line.isWhitespace(5));
    }

    @Test
    void isWhitespaceFalseForLetterAndEmoji() {
        GraphemeLine line = GraphemeLine.of(str('a', GRINNING, HAN, ZWSP));
        assertFalse(line.isWhitespace(0));
        assertFalse(line.isWhitespace(1));
        assertFalse(line.isWhitespace(2));
        assertFalse(line.isWhitespace(3));
    }

    @Test
    void sanitizedTextWithSeparatorsIsAccepted() {
        final GraphemeLine line = GraphemeLine.of(GraphemeLine.sanitize("a\u2028b\u2029c"));
        assertEquals("a b c", line.text());
        assertEquals(5, line.totalWidth());
    }

    @Test
    void overLongClusterIsMeasuredByItsKeptCodePoints() {
        // Code point 33 of the cluster is the spacing mark U+093E; the buffer drops it, so it adds nothing.
        final GraphemeLine line = GraphemeLine.of("a" + "\u0301".repeat(31) + "\u093E" + "z");
        assertEquals(2, line.clusterCount());
        assertEquals(1, line.width(0));
        assertEquals(2, line.totalWidth());
    }

    /**
     * Asserts that two lines index the same text the same way, through the public queries.
     */
    private static void assertSameIndex(@NotNull final GraphemeLine expected, @NotNull final GraphemeLine actual,
                                        @NotNull final String context) {
        assertEquals(expected.text(), actual.text(), context + ": text");
        assertEquals(expected.clusterCount(), actual.clusterCount(), context + ": cluster count");
        for (int position = 0; position <= expected.clusterCount(); position++) {
            assertEquals(expected.start(position), actual.start(position), context + ": start " + position);
            assertEquals(expected.column(position), actual.column(position), context + ": column " + position);
        }
    }

    @NotNull
    private static GraphemeLine replaced(@NotNull final String text, final int from, final int to,
                                         @NotNull final String insertion) {
        return GraphemeLine.of(text).replace(from, to, insertion);
    }

    @Test
    void replaceJoinsACombiningMarkWithTheClusterBefore() {
        final GraphemeLine edited = replaced("ab", 1, 1, "\u0301");

        assertSameIndex(GraphemeLine.of("a\u0301b"), edited, "accent");
        assertEquals(2, edited.clusterCount());
    }

    @Test
    void replacePairsARegionalIndicatorTypedBeforeAFlag() {
        // D E | flag of Germany; an F before it pairs with the D, the E is left alone.
        final String flag = "\uD83C\uDDE9\uD83C\uDDEA";
        final GraphemeLine edited = replaced("x" + flag + "y", 1, 1, "\uD83C\uDDEB");

        assertSameIndex(GraphemeLine.of("x\uD83C\uDDEB" + flag + "y"), edited, "regional indicator");
        assertEquals(4, edited.clusterCount());
    }

    @Test
    void replaceDeletesEverythingAndInsertsIntoEmptyText() {
        assertSameIndex(GraphemeLine.of(""), replaced("\u6F22x", 0, 2, ""), "delete all");
        assertSameIndex(GraphemeLine.of("\u6F22"), replaced("", 0, 0, "\u6F22"), "insert into empty");
        assertSameIndex(GraphemeLine.of("ab"), replaced("abc", 2, 3, ""), "delete at the end");
    }

    @Test
    void replaceWithNothingReturnsTheSameLine() {
        final GraphemeLine line = GraphemeLine.of("abc");

        assertSame(line, line.replace(1, 1, ""));
    }

    @Test
    void replaceRejectsIndicesInsideAClusterAndRejectedText() {
        final GraphemeLine line = GraphemeLine.of("\uD83D\uDE00x");

        assertIae("not a pair of cluster boundaries: 1, 1", () -> line.replace(1, 1, "a"));
        assertIae("not a pair of cluster boundaries: 2, 0", () -> line.replace(2, 0, "a"));
        assertIae("text contains a control character or unpaired surrogate at index 1",
                () -> line.replace(0, 0, "a\n"));
        assertEquals("insertion", assertThrows(NullPointerException.class, () -> line.replace(0, 0, null))
                .getMessage());
    }

    @Test
    void replaceInALongLineSegmentsOnlyAroundTheEdit() {
        final String text = "\u6F22ab".repeat(100_000);
        final GraphemeLine line = GraphemeLine.of(text);

        final GraphemeLine edited = line.replace(150_000, 150_000, "\u0301z");

        assertEquals(text.substring(0, 150_000) + "\u0301z" + text.substring(150_000), edited.text());
        assertEquals(300_001, edited.clusterCount());
        assertEquals(400_001, edited.totalWidth());
    }

    /**
     * Code points and short texts that move cluster boundaries when inserted or deleted.
     */
    @NotNull
    private static final String[] PIECES = {
            "a", "b", " ", "\u0301", "\u200B", "\u200D", "\uFE0F", "\u6F22", "\uD83D\uDE00", "\uD83C\uDDE9",
            "\uD83C\uDDEA", "\u1100", "\u1161", "\u11A8", "\uAC00", "\u0915", "\u094D", "\u093E", "\uD83C\uDFF4",
            "\uDB40\uDC67", "\u0600", "\uD83D\uDC68", "\u2764"
    };

    @NotNull
    private static String pieces(@NotNull final SplittableRandom random, final int max) {
        final StringBuilder text = new StringBuilder();
        final int count = random.nextInt(max + 1);
        for (int i = 0; i < count; i++) {
            final String piece = PIECES[random.nextInt(PIECES.length)];
            text.append(random.nextInt(25) == 0 ? piece.repeat(1 + random.nextInt(40)) : piece);
        }
        return text.toString();
    }

    @Test
    void replaceEqualsIndexingTheNewTextForRandomEdits() {
        for (long seed = 1; seed <= 3_000; seed++) {
            final SplittableRandom random = new SplittableRandom(seed);
            GraphemeLine line = GraphemeLine.of(pieces(random, 60));
            for (int edit = 0; edit < 8; edit++) {
                final int a = random.nextInt(line.clusterCount() + 1);
                final int b = random.nextInt(line.clusterCount() + 1);
                final int from = line.start(Math.min(a, b));
                final int to = line.start(Math.max(a, b));
                final String insertion = pieces(random, 4);
                final GraphemeLine edited = line.replace(from, to, insertion);
                final String expectedText = line.text().substring(0, from) + insertion + line.text().substring(to);
                assertSameIndex(GraphemeLine.of(expectedText), edited, "seed " + seed + " edit " + edit);
                line = edited;
            }
        }
    }

    @FuzzTest(maxDuration = "30s")
    void replaceEqualsIndexingTheNewTextForAnyEdit(@NotNull final FuzzedDataProvider data) {
        GraphemeLine line = GraphemeLine.of(GraphemeLine.sanitize(data.consumeString(200)));
        for (int edit = 0; edit < 4 && data.remainingBytes() > 0; edit++) {
            final int a = data.consumeInt(0, line.clusterCount());
            final int b = data.consumeInt(0, line.clusterCount());
            final int from = line.start(Math.min(a, b));
            final int to = line.start(Math.max(a, b));
            final String insertion = GraphemeLine.sanitize(data.consumeString(20));
            final GraphemeLine edited = line.replace(from, to, insertion);
            final String expectedText = line.text().substring(0, from) + insertion + line.text().substring(to);
            assertSameIndex(GraphemeLine.of(expectedText), edited, "fuzz edit " + edit);
            line = edited;
        }
    }
}
