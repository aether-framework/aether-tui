package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for Diff: the full and between factories, emptiness, and the validation and defensive copy
 * performed by the canonical constructor and by Diff.Change.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class DiffTest {

    @NotNull
    private static final String KAN = "\u6F22";
    @NotNull
    private static final Style A = Style.DEFAULT.withForeground(Color.indexed(1));
    @NotNull
    private static final Style B = Style.DEFAULT.withBackground(Color.indexed(4));

    @Contract(value = "_, _, _, _ -> new", pure = true)
    @NotNull
    private static Diff.Change change(@Range(from = 0, to = Integer.MAX_VALUE) final int x,
                                      @Range(from = 0, to = Integer.MAX_VALUE) final int y,
                                      @NotNull final String symbol, @NotNull final Style style) {
        return new Diff.Change(x, y, new Cell(symbol, style));
    }

    @Test
    void fullSkipsBlankCellsAndClears() {
        ScreenBuffer buffer = new ScreenBuffer(4, 2);
        buffer.putString(1, 0, "a", A);
        buffer.set(0, 1, new Cell(" ", B));
        buffer.putString(2, 1, KAN, A);
        buffer.setCursor(new Position(3, 1));

        Diff diff = Diff.full(buffer.toFrame());

        assertEquals(new Diff(4, 2, true,
                List.of(change(1, 0, "a", A), change(0, 1, " ", B), change(2, 1, KAN, A)),
                Optional.of(new Position(3, 1)), true), diff);
        assertFalse(diff.isEmpty());
    }

    @Test
    void fullOfZeroSizeFrame() {
        assertEquals(new Diff(0, 0, true, List.of(), Optional.empty(), true), Diff.full(Frame.blank(0, 0)));
        assertEquals(new Diff(0, 5, true, List.of(), Optional.empty(), true), Diff.full(Frame.blank(0, 5)));
        assertFalse(Diff.full(Frame.blank(0, 0)).isEmpty());
    }

    @Test
    void betweenIdenticalIsEmpty() {
        Frame frame = Frame.blank(3, 2).withCursor(new Position(1, 1));
        Diff same = Diff.between(frame, frame);
        assertTrue(same.isEmpty());
        assertEquals(new Diff(3, 2, false, List.of(), Optional.of(new Position(1, 1)), false), same);

        ScreenBuffer first = new ScreenBuffer(3, 1);
        first.putString(0, 0, "a" + KAN, A);
        ScreenBuffer second = new ScreenBuffer(3, 1);
        second.putString(0, 0, "a" + KAN, A);
        assertTrue(Diff.between(first.toFrame(), second.toFrame()).isEmpty());
    }

    @Test
    void betweenReportsChangedHeadsRowMajor() {
        ScreenBuffer buffer = new ScreenBuffer(3, 2);
        buffer.putString(0, 0, "abc", A);
        buffer.putString(0, 1, "def", A);
        Frame previous = buffer.toFrame();

        buffer.putString(2, 1, "X", A);
        buffer.putString(0, 0, "Y", A);
        buffer.putString(1, 1, "Z", A);
        buffer.restyle(1, 0, 1, 1, style -> B);
        Diff diff = Diff.between(previous, buffer.toFrame());

        assertEquals(List.of(change(0, 0, "Y", A), change(1, 0, "b", B), change(1, 1, "Z", A), change(2, 1, "X", A)),
                diff.changes());
        assertFalse(diff.clearScreen());
        assertFalse(diff.cursorChanged());
        assertEquals(3, diff.width());
        assertEquals(2, diff.height());
    }

    @Test
    void betweenNeverEmitsContinuations() {
        ScreenBuffer buffer = new ScreenBuffer(4, 1);
        buffer.putString(1, 0, KAN, A);
        Diff diff = Diff.between(Frame.blank(4, 1), buffer.toFrame());
        assertEquals(List.of(change(1, 0, KAN, A)), diff.changes());
    }

    @Test
    void betweenWideReplacedByTwoNarrow() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        buffer.putString(0, 0, KAN, A);
        Frame previous = buffer.toFrame();
        buffer.putString(0, 0, "ab", A);
        Diff diff = Diff.between(previous, buffer.toFrame());
        assertEquals(List.of(change(0, 0, "a", A), change(1, 0, "b", A)), diff.changes());
    }

    @Test
    void betweenSizeMismatchIsFull() {
        ScreenBuffer buffer = new ScreenBuffer(4, 1);
        buffer.putString(0, 0, "ab", A);
        Frame next = buffer.toFrame();
        assertEquals(Diff.full(next), Diff.between(Frame.blank(3, 1), next));
        assertEquals(Diff.full(next), Diff.between(Frame.blank(4, 2), next));
        assertEquals(Diff.full(Frame.blank(0, 0)), Diff.between(next, Frame.blank(0, 0)));
    }

    @Test
    void betweenCursorChangedOnly() {
        Frame hidden = Frame.blank(3, 1);
        Frame shown = hidden.withCursor(new Position(2, 0));

        assertEquals(new Diff(3, 1, false, List.of(), Optional.of(new Position(2, 0)), true),
                Diff.between(hidden, shown));
        assertEquals(new Diff(3, 1, false, List.of(), Optional.empty(), true), Diff.between(shown, hidden));
        assertEquals(new Diff(3, 1, false, List.of(), Optional.of(new Position(1, 0)), true),
                Diff.between(shown, hidden.withCursor(new Position(1, 0))));
        assertFalse(Diff.between(hidden, shown).isEmpty());
    }

    @Test
    void constructorCopiesChanges() {
        List<Diff.Change> source = new ArrayList<>(List.of(change(0, 0, "a", A)));
        Diff diff = new Diff(3, 1, false, source, Optional.empty(), false);
        source.add(change(1, 0, "b", A));
        assertEquals(List.of(change(0, 0, "a", A)), diff.changes());
        assertThrows(UnsupportedOperationException.class, () -> diff.changes().add(change(2, 0, "c", A)));
    }

    @Test
    void constructorRejectsOutOfOrder() {
        assertThrows(IllegalArgumentException.class, () -> new Diff(3, 2, false,
                List.of(change(1, 0, "a", A), change(0, 0, "b", A)), Optional.empty(), false));
        assertThrows(IllegalArgumentException.class, () -> new Diff(6, 2, false,
                List.of(change(0, 1, "a", A), change(5, 0, "b", A)), Optional.empty(), false));
        assertThrows(IllegalArgumentException.class, () -> new Diff(3, 1, false,
                List.of(change(0, 0, "a", A), change(0, 0, "b", A)), Optional.empty(), false));
    }

    @Test
    void constructorRejectsOverlap() {
        assertThrows(IllegalArgumentException.class, () -> new Diff(3, 1, false,
                List.of(change(0, 0, KAN, A), change(1, 0, "a", A)), Optional.empty(), false));
        Diff adjacent = new Diff(3, 1, false, List.of(change(0, 0, KAN, A), change(2, 0, "a", A)),
                Optional.empty(), false);
        assertEquals(2, adjacent.changes().size());
    }

    @Test
    void constructorRejectsWideAtLastColumn() {
        assertThrows(IllegalArgumentException.class, () -> new Diff(3, 1, false,
                List.of(change(2, 0, KAN, A)), Optional.empty(), false));
        assertThrows(IllegalArgumentException.class, () -> new Diff(3, 1, false,
                List.of(change(3, 0, "a", A)), Optional.empty(), false));
        assertThrows(IllegalArgumentException.class, () -> new Diff(3, 1, false,
                List.of(change(0, 1, "a", A)), Optional.empty(), false));
        assertThrows(IllegalArgumentException.class, () -> new Diff(-1, 1, false,
                List.of(), Optional.empty(), false));
        assertThrows(IllegalArgumentException.class, () -> new Diff(1, -1, false,
                List.of(), Optional.empty(), false));
        assertThrows(IllegalArgumentException.class, () -> new Diff(Integer.MAX_VALUE, 1, false,
                List.of(change(Integer.MAX_VALUE, 0, KAN, A)), Optional.empty(), false));
    }

    @Test
    void constructorRejectsCursorOutside() {
        assertThrows(IllegalArgumentException.class, () -> new Diff(3, 1, false,
                List.of(), Optional.of(new Position(3, 0)), true));
        assertThrows(IllegalArgumentException.class, () -> new Diff(3, 1, false,
                List.of(), Optional.of(new Position(0, 1)), true));
        assertThrows(IllegalArgumentException.class, () -> new Diff(0, 0, true,
                List.of(), Optional.of(new Position(0, 0)), true));
    }

    @Test
    void changeRejectsContinuationAndNegative() {
        assertThrows(IllegalArgumentException.class, () -> new Diff.Change(0, 0, Cell.continuation(A)));
        assertThrows(IllegalArgumentException.class, () -> new Diff.Change(-1, 0, Cell.BLANK));
        assertThrows(IllegalArgumentException.class, () -> new Diff.Change(0, -1, Cell.BLANK));
        assertThrows(NullPointerException.class, () -> new Diff.Change(0, 0, null));
    }

    @Test
    void nullsRejected() {
        Frame frame = Frame.blank(1, 1);
        assertThrows(NullPointerException.class, () -> Diff.full(null));
        assertThrows(NullPointerException.class, () -> Diff.between(null, frame));
        assertThrows(NullPointerException.class, () -> Diff.between(frame, null));
        assertThrows(NullPointerException.class, () -> new Diff(1, 1, false, null, Optional.empty(), false));
        assertThrows(NullPointerException.class, () -> new Diff(1, 1, false, List.of(), null, false));
        assertThrows(NullPointerException.class, () -> new Diff(1, 1, false,
                Arrays.asList((Diff.Change) null), Optional.empty(), false));
    }
}
