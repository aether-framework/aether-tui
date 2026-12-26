package de.splatgames.aether.tui.render;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for ScreenBuffer: bounds checks, the repair of wide-character pairs by set, the clipping
 * and sanitizing of putString, fill, restyle and draw, the cursor operations, snapshot isolation
 * and zero-sized buffers.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class ScreenBufferTest {

    @NotNull
    private static final String KAN = "\u6F22";
    @NotNull
    private static final String JI = "\u5B57";
    @NotNull
    private static final Style A = Style.DEFAULT.withForeground(Color.indexed(1));
    @NotNull
    private static final Style B = Style.DEFAULT.withForeground(Color.indexed(2));
    @NotNull
    private static final Style C = Style.DEFAULT.withForeground(Color.indexed(3));

    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    private static Cell cell(@NotNull final String symbol, @NotNull final Style style) {
        return new Cell(symbol, style);
    }

    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private static List<Cell> row(@NotNull final ScreenBuffer buffer,
                                  @Range(from = 0, to = Integer.MAX_VALUE) final int y) {
        Cell[] cells = new Cell[buffer.width()];
        for (int x = 0; x < buffer.width(); x++) {
            cells[x] = buffer.get(x, y);
        }
        return List.of(cells);
    }

    @Test
    void constructorRejectsNegative() {
        assertThrows(IllegalArgumentException.class, () -> new ScreenBuffer(-1, 1));
        assertThrows(IllegalArgumentException.class, () -> new ScreenBuffer(1, -1));
    }

    @Test
    void newBufferIsBlank() {
        ScreenBuffer buffer = new ScreenBuffer(4, 3);
        assertEquals(4, buffer.width());
        assertEquals(3, buffer.height());
        assertEquals(Optional.empty(), buffer.cursor());
        assertEquals(Frame.blank(4, 3), buffer.toFrame());
    }

    @Test
    void setAndGet() {
        ScreenBuffer buffer = new ScreenBuffer(3, 2);
        buffer.set(2, 1, cell("x", A));
        assertEquals(cell("x", A), buffer.get(2, 1));
        assertEquals(Cell.BLANK, buffer.get(1, 1));
        buffer.set(2, 1, cell("y", B));
        assertEquals(cell("y", B), buffer.get(2, 1));
    }

    @Test
    void setOutOfBoundsThrows() {
        ScreenBuffer buffer = new ScreenBuffer(3, 2);
        assertThrows(IndexOutOfBoundsException.class, () -> buffer.set(-1, 0, Cell.BLANK));
        assertThrows(IndexOutOfBoundsException.class, () -> buffer.set(3, 0, Cell.BLANK));
        assertThrows(IndexOutOfBoundsException.class, () -> buffer.set(0, 2, Cell.BLANK));
        assertThrows(IndexOutOfBoundsException.class, () -> buffer.set(0, -1, Cell.BLANK));
        assertThrows(IndexOutOfBoundsException.class, () -> buffer.get(3, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> buffer.get(0, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> buffer.get(-1, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> buffer.get(0, -1));
        assertThrows(NullPointerException.class, () -> buffer.set(0, 0, null));
    }

    @Test
    void setRejectsContinuation() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        assertThrows(IllegalArgumentException.class, () -> buffer.set(1, 0, Cell.continuation(A)));
        assertEquals(Frame.blank(3, 1), buffer.toFrame());
    }

    @Test
    void setRejectsWideInLastColumn() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        assertThrows(IllegalArgumentException.class, () -> buffer.set(2, 0, cell(KAN, A)));
        assertEquals(Frame.blank(3, 1), buffer.toFrame());
    }

    @Test
    void setWideCreatesContinuation() {
        ScreenBuffer buffer = new ScreenBuffer(4, 1);
        buffer.set(1, 0, cell(KAN, A));
        assertEquals(List.of(Cell.BLANK, cell(KAN, A), Cell.continuation(A), Cell.BLANK), row(buffer, 0));
    }

    @Test
    void setOnContinuationBlanksHead() {
        ScreenBuffer buffer = new ScreenBuffer(4, 1);
        buffer.set(1, 0, cell(KAN, A));
        buffer.set(2, 0, cell("x", B));
        assertEquals(List.of(Cell.BLANK, cell(" ", A), cell("x", B), Cell.BLANK), row(buffer, 0));
    }

    @Test
    void setWideOnContinuationBlanksHead() {
        ScreenBuffer buffer = new ScreenBuffer(5, 1);
        buffer.set(1, 0, cell(KAN, A));
        buffer.set(2, 0, cell(JI, B));
        assertEquals(List.of(Cell.BLANK, cell(" ", A), cell(JI, B), Cell.continuation(B), Cell.BLANK),
                row(buffer, 0));
    }

    @Test
    void setNarrowOnWideHeadBlanksContinuation() {
        ScreenBuffer buffer = new ScreenBuffer(4, 1);
        buffer.set(1, 0, cell(KAN, A));
        buffer.set(1, 0, cell("x", B));
        assertEquals(List.of(Cell.BLANK, cell("x", B), cell(" ", A), Cell.BLANK), row(buffer, 0));
    }

    @Test
    void setWideOverWideHeadAtRightBlanksItsContinuation() {
        ScreenBuffer buffer = new ScreenBuffer(5, 1);
        buffer.set(2, 0, cell(JI, A));
        buffer.set(1, 0, cell(KAN, B));
        assertEquals(List.of(Cell.BLANK, cell(KAN, B), Cell.continuation(B), cell(" ", A), Cell.BLANK),
                row(buffer, 0));
    }

    @Test
    void setWideOverSameWidePosition() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        buffer.set(0, 0, cell(KAN, A));
        buffer.set(0, 0, cell(JI, B));
        assertEquals(List.of(cell(JI, B), Cell.continuation(B), Cell.BLANK), row(buffer, 0));
    }

    @Test
    void putStringReturnsEndColumn() {
        ScreenBuffer buffer = new ScreenBuffer(10, 1);
        assertEquals(4, buffer.putString(2, 0, "ab", A));
        assertEquals("  ab      ", buffer.toFrame().rowText(0));
        assertEquals(cell("a", A), buffer.get(2, 0));
        assertEquals(8, buffer.putString(4, 0, KAN + JI, B));
        assertEquals(3, buffer.putString(3, 0, "", B));
    }

    @Test
    void putStringClipsRight() {
        ScreenBuffer buffer = new ScreenBuffer(4, 1);
        assertEquals(6, buffer.putString(2, 0, "abcd", A));
        assertEquals(List.of(Cell.BLANK, Cell.BLANK, cell("a", A), cell("b", A)), row(buffer, 0));
        assertEquals(9, buffer.putString(5, 0, "abcd", A));
        assertEquals(List.of(Cell.BLANK, Cell.BLANK, cell("a", A), cell("b", A)), row(buffer, 0));
    }

    @Test
    void putStringWideAtLastColumnWritesBlank() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        assertEquals(4, buffer.putString(1, 0, "a" + KAN, A));
        assertEquals(List.of(Cell.BLANK, cell("a", A), cell(" ", A)), row(buffer, 0));
    }

    @Test
    void putStringNegativeX() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        assertEquals(2, buffer.putString(-2, 0, "abcd", A));
        assertEquals(List.of(cell("c", A), cell("d", A), Cell.BLANK), row(buffer, 0));
        assertEquals(-1, buffer.putString(-5, 0, "abcd", B));
        assertEquals(List.of(cell("c", A), cell("d", A), Cell.BLANK), row(buffer, 0));
    }

    @Test
    void putStringWideStraddlingLeftEdge() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        assertEquals(2, buffer.putString(-1, 0, KAN + "x", A));
        assertEquals(List.of(cell(" ", A), cell("x", A), Cell.BLANK), row(buffer, 0));
    }

    @Test
    void putStringRowOutsideWritesNothingButReturnsWidth() {
        ScreenBuffer buffer = new ScreenBuffer(3, 2);
        assertEquals(3, buffer.putString(0, 2, "abc", A));
        assertEquals(3, buffer.putString(1, -1, KAN, A));
        assertEquals(Frame.blank(3, 2), buffer.toFrame());
    }

    @Test
    void putStringReplacesControlsAndSurrogates() {
        ScreenBuffer buffer = new ScreenBuffer(10, 2);
        assertEquals(8, buffer.putString(0, 0, "a\tb\u001B[31m", A));
        assertEquals("a\uFFFDb\uFFFD[31m  ", buffer.toFrame().rowText(0));
        assertEquals(cell("\uFFFD", A), buffer.get(1, 0));
        assertEquals(3, buffer.putString(0, 1, "a\uD800b", A));
        assertEquals(5, buffer.putString(3, 1, "\r\n", A));
        assertEquals("a\uFFFDb\uFFFD\uFFFD     ", buffer.toFrame().rowText(1));
    }

    @Test
    void putStringSkipsZeroWidthClusters() {
        ScreenBuffer buffer = new ScreenBuffer(4, 1);
        assertEquals(2, buffer.putString(0, 0, "\u0301ab", A));
        assertEquals(List.of(cell("a", A), cell("b", A), Cell.BLANK, Cell.BLANK), row(buffer, 0));
        assertEquals(4, buffer.putString(2, 0, "e\u0301\u200Bz", B));
        assertEquals(List.of(cell("a", A), cell("b", A), cell("e\u0301", B), cell("z", B)), row(buffer, 0));
    }

    @Test
    void putStringOverflowThrowsArithmetic() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        assertThrows(ArithmeticException.class, () -> buffer.putString(Integer.MAX_VALUE, 0, "ab", A));
        assertEquals(Integer.MAX_VALUE, buffer.putString(Integer.MAX_VALUE - 2, 0, "ab", A));
        assertEquals(Integer.MAX_VALUE, buffer.putString(Integer.MAX_VALUE, 0, "", A));
        assertEquals(Integer.MIN_VALUE + 2, buffer.putString(Integer.MIN_VALUE, 0, "ab", A));
        assertEquals(Frame.blank(3, 1), buffer.toFrame());
    }

    @Test
    void putStringRejectsNulls() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        assertThrows(NullPointerException.class, () -> buffer.putString(0, 0, null, A));
        assertThrows(NullPointerException.class, () -> buffer.putString(0, 0, "a", null));
    }

    @Test
    void fillClipsAndRepairsPairs() {
        ScreenBuffer buffer = new ScreenBuffer(6, 2);
        buffer.putString(0, 0, KAN + JI + "ab", A);
        buffer.fill(1, 0, 2, 1, cell(".", B));
        assertEquals(List.of(cell(" ", A), cell(".", B), cell(".", B), cell(" ", A), cell("a", A), cell("b", A)),
                row(buffer, 0));
        assertEquals(List.of(Cell.BLANK, Cell.BLANK, Cell.BLANK, Cell.BLANK, Cell.BLANK, Cell.BLANK),
                row(buffer, 1));

        buffer.fill(4, 1, 10, 10, cell("#", C));
        assertEquals(List.of(Cell.BLANK, Cell.BLANK, Cell.BLANK, Cell.BLANK, cell("#", C), cell("#", C)),
                row(buffer, 1));

        ScreenBuffer all = new ScreenBuffer(2, 2);
        all.fill(-5, -5, 100, 100, cell("#", C));
        assertEquals(List.of(cell("#", C), cell("#", C)), row(all, 0));
        assertEquals(List.of(cell("#", C), cell("#", C)), row(all, 1));
    }

    @Test
    void fillRejectsNegativeSizeAndWideCell() {
        ScreenBuffer buffer = new ScreenBuffer(3, 3);
        assertThrows(IllegalArgumentException.class, () -> buffer.fill(0, 0, -1, 1, Cell.BLANK));
        assertThrows(IllegalArgumentException.class, () -> buffer.fill(0, 0, 1, -1, Cell.BLANK));
        assertThrows(IllegalArgumentException.class, () -> buffer.fill(0, 0, 1, 1, cell(KAN, A)));
        assertThrows(IllegalArgumentException.class, () -> buffer.fill(0, 0, 1, 1, Cell.continuation(A)));
        assertThrows(NullPointerException.class, () -> buffer.fill(0, 0, 1, 1, null));
        assertEquals(Frame.blank(3, 3), buffer.toFrame());
    }

    @Test
    void fillOutsideIsNoOp() {
        ScreenBuffer buffer = new ScreenBuffer(3, 3);
        buffer.fill(10, 0, 2, 2, cell("#", A));
        buffer.fill(-5, 0, 5, 1, cell("#", A));
        buffer.fill(0, 3, 1, 1, cell("#", A));
        buffer.fill(0, -2, 3, 2, cell("#", A));
        buffer.fill(0, 0, 0, 5, cell("#", A));
        buffer.fill(1, 1, 1, 0, cell("#", A));
        buffer.fill(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, cell("#", A));
        assertEquals(Frame.blank(3, 3), buffer.toFrame());
    }

    @Test
    void restyleCallsStylerOncePerHead() {
        ScreenBuffer buffer = new ScreenBuffer(6, 1);
        buffer.putString(0, 0, "a" + KAN + "b" + JI, A);
        AtomicInteger calls = new AtomicInteger();
        buffer.restyle(2, 0, 3, 1, style -> {
            calls.incrementAndGet();
            return style.withBold(true);
        });
        Style bold = A.withBold(true);
        assertEquals(3, calls.get());
        assertEquals(List.of(cell("a", A), cell(KAN, bold), Cell.continuation(bold), cell("b", bold), cell(JI, bold),
                Cell.continuation(bold)), row(buffer, 0));
    }

    @Test
    void restyleKeepsSymbols() {
        ScreenBuffer buffer = new ScreenBuffer(4, 2);
        buffer.putString(0, 0, "ab" + KAN, A);
        buffer.putString(0, 1, "cd", A);
        buffer.restyle(-1, -1, 10, 10, style -> B);
        assertEquals(List.of(cell("a", B), cell("b", B), cell(KAN, B), Cell.continuation(B)), row(buffer, 0));
        assertEquals(List.of(cell("c", B), cell("d", B), cell(" ", B), cell(" ", B)), row(buffer, 1));
    }

    @Test
    void restyleEmptyOrOutsideRegionCallsNothing() {
        ScreenBuffer buffer = new ScreenBuffer(3, 3);
        UnaryOperator<Style> failing = style -> {
            throw new AssertionError("styler must not be called");
        };
        buffer.restyle(0, 0, 0, 3, failing);
        buffer.restyle(0, 0, 3, 0, failing);
        buffer.restyle(3, 0, 5, 5, failing);
        buffer.restyle(-5, 0, 5, 5, failing);
        buffer.restyle(0, 3, 3, 3, failing);
        assertEquals(Frame.blank(3, 3), buffer.toFrame());
        assertThrows(IllegalArgumentException.class, () -> buffer.restyle(0, 0, -1, 1, failing));
        assertThrows(IllegalArgumentException.class, () -> buffer.restyle(0, 0, 1, -1, failing));
        assertThrows(NullPointerException.class, () -> buffer.restyle(0, 0, 1, 1, null));
    }

    @Test
    void restyleNullResultThrows() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> buffer.restyle(0, 0, 1, 1, style -> null));
        assertEquals("styler result", exception.getMessage());
        assertEquals(Frame.blank(3, 1), buffer.toFrame());
    }

    @Test
    void restylePropagatesStylerExceptionKeepingVisitedStylesAndWidePairConsistency() {
        ScreenBuffer buffer = new ScreenBuffer(4, 1);
        buffer.putString(0, 0, "a" + KAN, A);
        AtomicInteger calls = new AtomicInteger();
        RuntimeException failure = new RuntimeException("boom");
        RuntimeException thrown = assertThrows(RuntimeException.class, () -> buffer.restyle(0, 0, 4, 1, style -> {
            if (calls.incrementAndGet() == 2) {
                throw failure;
            }
            return style.withBold(true);
        }));
        assertEquals(failure, thrown);
        assertEquals(2, calls.get());
        Style bold = A.withBold(true);
        assertEquals(List.of(cell("a", bold), cell(KAN, A), Cell.continuation(A), Cell.BLANK), row(buffer, 0));
    }

    @Test
    void drawCopiesWithOffset() {
        ScreenBuffer source = new ScreenBuffer(3, 2);
        source.putString(0, 0, "ab", A);
        source.putString(0, 1, "cde", B);

        ScreenBuffer target = new ScreenBuffer(5, 4);
        target.fill(0, 0, 5, 4, cell(".", C));
        target.draw(1, 1, source.toFrame());

        Cell dot = cell(".", C);
        assertEquals(List.of(dot, dot, dot, dot, dot), row(target, 0));
        assertEquals(List.of(dot, cell("a", A), cell("b", A), Cell.BLANK, dot), row(target, 1));
        assertEquals(List.of(dot, cell("c", B), cell("d", B), cell("e", B), dot), row(target, 2));
        assertEquals(List.of(dot, dot, dot, dot, dot), row(target, 3));
        assertEquals(Optional.empty(), target.cursor());
    }

    @Test
    void drawClipsVertically() {
        ScreenBuffer source = new ScreenBuffer(1, 3);
        source.putString(0, 0, "a", A);
        source.putString(0, 1, "b", A);
        source.putString(0, 2, "c", A);
        ScreenBuffer target = new ScreenBuffer(1, 2);
        target.draw(0, -2, source.toFrame());
        assertEquals(List.of(cell("c", A)), row(target, 0));
        assertEquals(List.of(Cell.BLANK), row(target, 1));
    }

    @Test
    void drawClipsWideAtBothEdges() {
        ScreenBuffer source = new ScreenBuffer(4, 1);
        source.putString(0, 0, KAN + JI, A);
        Frame frame = source.toFrame();
        Cell dot = cell(".", C);

        ScreenBuffer left = new ScreenBuffer(3, 1);
        left.fill(0, 0, 3, 1, dot);
        left.draw(-1, 0, frame);
        assertEquals(List.of(cell(" ", A), cell(JI, A), Cell.continuation(A)), row(left, 0));

        ScreenBuffer right = new ScreenBuffer(3, 1);
        right.fill(0, 0, 3, 1, dot);
        right.draw(2, 0, frame);
        assertEquals(List.of(dot, dot, cell(" ", A)), row(right, 0));

        ScreenBuffer farLeft = new ScreenBuffer(3, 1);
        farLeft.fill(0, 0, 3, 1, dot);
        farLeft.draw(-2, 0, frame);
        assertEquals(List.of(cell(JI, A), Cell.continuation(A), dot), row(farLeft, 0));
    }

    @Test
    void drawTranslatesCursorWhenInside() {
        ScreenBuffer source = new ScreenBuffer(3, 1);
        source.setCursor(new Position(1, 0));
        ScreenBuffer target = new ScreenBuffer(5, 5);
        target.draw(2, 3, source.toFrame());
        assertEquals(Optional.of(new Position(3, 3)), target.cursor());
        target.draw(-1, 0, source.toFrame());
        assertEquals(Optional.of(new Position(0, 0)), target.cursor());
    }

    @Test
    void drawKeepsCursorWhenOutside() {
        ScreenBuffer target = new ScreenBuffer(5, 1);
        target.setCursor(new Position(0, 0));

        ScreenBuffer source = new ScreenBuffer(3, 1);
        source.setCursor(new Position(2, 0));
        target.draw(4, 0, source.toFrame());
        assertEquals(Optional.of(new Position(0, 0)), target.cursor());
        target.draw(-3, 0, source.toFrame());
        assertEquals(Optional.of(new Position(0, 0)), target.cursor());
        target.draw(0, 1, source.toFrame());
        assertEquals(Optional.of(new Position(0, 0)), target.cursor());

        target.draw(0, 0, Frame.blank(3, 1));
        assertEquals(Optional.of(new Position(0, 0)), target.cursor());
        assertThrows(NullPointerException.class, () -> target.draw(0, 0, null));
    }

    @Test
    void clearResetsCellsAndCursor() {
        ScreenBuffer buffer = new ScreenBuffer(3, 2);
        buffer.putString(0, 0, KAN + "a", A);
        buffer.setCursor(new Position(2, 1));
        buffer.clear();
        assertEquals(Frame.blank(3, 2), buffer.toFrame());
        assertEquals(Optional.empty(), buffer.cursor());
    }

    @Test
    void setCursorRejectsOutside() {
        ScreenBuffer buffer = new ScreenBuffer(3, 2);
        assertThrows(IllegalArgumentException.class, () -> buffer.setCursor(new Position(3, 0)));
        assertThrows(IllegalArgumentException.class, () -> buffer.setCursor(new Position(0, 2)));
        assertThrows(NullPointerException.class, () -> buffer.setCursor(null));
        assertEquals(Optional.empty(), buffer.cursor());
        buffer.setCursor(new Position(2, 1));
        assertEquals(Optional.of(new Position(2, 1)), buffer.cursor());
    }

    @Test
    void hideCursor() {
        ScreenBuffer buffer = new ScreenBuffer(3, 2);
        buffer.setCursor(new Position(1, 1));
        buffer.hideCursor();
        assertEquals(Optional.empty(), buffer.cursor());
        buffer.hideCursor();
        assertEquals(Optional.empty(), buffer.cursor());
    }

    @Test
    void toFrameIsIsolatedFromLaterMutation() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        buffer.putString(0, 0, "ab", A);
        buffer.setCursor(new Position(2, 0));
        Frame snapshot = buffer.toFrame();
        Frame equalSnapshot = buffer.toFrame();

        buffer.putString(0, 0, "xyz", B);
        buffer.hideCursor();

        assertEquals("ab ", snapshot.rowText(0));
        assertEquals(cell("a", A), snapshot.cell(0, 0));
        assertEquals(Optional.of(new Position(2, 0)), snapshot.cursor());
        assertEquals(equalSnapshot, snapshot);
    }

    @Test
    void zeroSizeBufferOperationsAreNoOps() {
        for (int[] size : new int[][] {{0, 0}, {0, 3}, {3, 0}}) {
            ScreenBuffer buffer = new ScreenBuffer(size[0], size[1]);
            assertEquals(2, buffer.putString(0, 0, "ab", A));
            buffer.fill(0, 0, 5, 5, cell("#", A));
            buffer.restyle(0, 0, 5, 5, style -> B);
            ScreenBuffer source = new ScreenBuffer(2, 2);
            source.setCursor(new Position(0, 0));
            buffer.draw(0, 0, source.toFrame());
            buffer.clear();
            assertEquals(Optional.empty(), buffer.cursor());
            assertThrows(IllegalArgumentException.class, () -> buffer.setCursor(new Position(0, 0)));
            assertEquals(Frame.blank(size[0], size[1]), buffer.toFrame());
        }
    }

    @Test
    void zeroWidthBufferWideClusterAtLeftEdgeIsNoOp() {
        for (int[] size : new int[][] {{0, 1}, {0, 3}}) {
            ScreenBuffer buffer = new ScreenBuffer(size[0], size[1]);
            assertEquals(1, buffer.putString(-1, 0, KAN, A));
            assertEquals(Frame.blank(size[0], size[1]), buffer.toFrame());

            ScreenBuffer wideSource = new ScreenBuffer(2, 1);
            wideSource.putString(0, 0, KAN, A);
            buffer.draw(-1, 0, wideSource.toFrame());
            assertEquals(Frame.blank(size[0], size[1]), buffer.toFrame());
        }
    }

    @Test
    @DisplayName("putString writes U+2028 and U+2029 as replacement cells, and the bytes never reach the output")
    void putStringReplacesLineAndParagraphSeparators() {
        final ScreenBuffer screen = new ScreenBuffer(20, 1);

        final int end = screen.putString(0, 0, "a\u2028b\u2029c", Style.DEFAULT);
        final String output = new String(AnsiWriter.encode(Diff.full(screen.toFrame())), StandardCharsets.UTF_8);

        assertEquals(5, end);
        assertEquals("\uFFFD", screen.get(1, 0).symbol());
        assertEquals("b", screen.get(2, 0).symbol());
        assertEquals("\uFFFD", screen.get(3, 0).symbol());
        assertEquals("c", screen.get(4, 0).symbol());
        assertFalse(output.contains("\u2028"), "U+2028 in the output");
        assertFalse(output.contains("\u2029"), "U+2029 in the output");
    }

    @Test
    @DisplayName("putString keeps 32 code points of a cluster of 40000 combining marks in one cell")
    void putStringCutsOverLongCluster() {
        final ScreenBuffer screen = new ScreenBuffer(4, 1);

        final int end = screen.putString(0, 0, "a" + "\u0301".repeat(40_000) + "b", Style.DEFAULT);

        assertEquals(2, end);
        assertEquals("a" + "\u0301".repeat(31), screen.get(0, 0).symbol());
        assertEquals("b", screen.get(1, 0).symbol());
    }

    @Test
    @DisplayName("putString advances by the width of the kept code points of a cluster")
    void putStringAdvancesByTheKeptWidth() {
        final ScreenBuffer screen = new ScreenBuffer(4, 1);

        final int end = screen.putString(0, 0, "a" + "\u0301".repeat(31) + "\u093E" + "z", Style.DEFAULT);

        assertEquals(2, end);
        assertEquals("a" + "\u0301".repeat(31), screen.get(0, 0).symbol());
        assertEquals("z", screen.get(1, 0).symbol());
    }

    /**
     * Code points and short texts that exercise every rule of sanitizing, segmenting and
     * measuring: controls, the two separators, lone surrogates, marks, joiners, wide characters,
     * regional indicators, Hangul jamo, Indic conjuncts and spacing marks.
     */
    @NotNull
    private static final String[] TRICKY = {
            "a", "Z", " ", "~", "\n", "\r", "\r\n", "\t", "\u001B", "\u007F", "\u0085", "\u009B",
            "\u2028", "\u2029", "\uD800", "\uDC00", "\u0301", "\u200B", "\u200D", "\uFE0F", "\u00AD",
            "\u6F22", "\uD83D\uDE00", "\uD83C\uDDE9", "\uD83C\uDDEA", "\u1100", "\u1161", "\u11A8",
            "\u0915", "\u094D", "\u093E", "\uD83C\uDFF4", "\uDB40\uDC67", "\u202E", "\u0600"
    };

    @NotNull
    private static String randomText(@NotNull final SplittableRandom random, final int maxPieces) {
        final StringBuilder text = new StringBuilder();
        final int pieces = random.nextInt(maxPieces + 1);
        for (int i = 0; i < pieces; i++) {
            final String piece = TRICKY[random.nextInt(TRICKY.length)];
            // Now and then a long run, so that clusters over the code point limit occur.
            text.append(random.nextInt(20) == 0 ? piece.repeat(1 + random.nextInt(60)) : piece);
        }
        return text.toString();
    }

    /**
     * Checks the rules every written frame keeps for any text: the advance agrees with
     * TextWidth, every head is a valid cell within the code point limit, and the encoded output
     * contains neither separator nor any C0 or C1 control other than the ESC of a sequence.
     */
    private static void assertPutStringRules(@NotNull final String text, final int x, final int width,
                                             @NotNull final String context) {
        final ScreenBuffer screen = new ScreenBuffer(width, 1);

        final int end = screen.putString(x, 0, text, Style.DEFAULT);

        assertEquals(x + TextWidth.of(text), end, context);
        for (int column = 0; column < width; column++) {
            final Cell cell = screen.get(column, 0);
            final long codePoints = cell.symbol().codePoints().count();
            final String where = context + " cell " + column;
            assertTrue(codePoints <= Cell.MAX_SYMBOL_CODE_POINTS, where);
            cell.symbol().codePoints().forEach(codePoint -> assertFalse(
                    TextWidth.isReplaced(codePoint, Character.getType(codePoint)),
                    where + " holds U+" + Integer.toHexString(codePoint)));
        }
        final String output = new String(AnsiWriter.encode(Diff.full(screen.toFrame())), StandardCharsets.UTF_8);
        output.codePoints().forEach(codePoint -> assertTrue(
                codePoint == 0x1B || !TextWidth.isReplaced(codePoint, Character.getType(codePoint)),
                context + " output holds U+" + Integer.toHexString(codePoint)));
    }

    @Test
    @DisplayName("for random texts, putString agrees with TextWidth and writes only valid cells")
    void putStringRulesHoldForRandomTexts() {
        for (long seed = 1; seed <= 2_000; seed++) {
            final SplittableRandom random = new SplittableRandom(seed);
            final String text = randomText(random, 40);
            final int width = random.nextInt(30);
            final int x = random.nextInt(width + 10) - 5;
            assertPutStringRules(text, x, width, "seed " + seed);
        }
    }

    @FuzzTest(maxDuration = "30s")
    void putStringRulesHoldForAnyText(@NotNull final FuzzedDataProvider data) {
        final int width = data.consumeInt(0, 40);
        final int x = data.consumeInt(-50, 50);
        final String text = data.consumeRemainingAsString();
        assertPutStringRules(text, x, width, "fuzz");
    }
}
