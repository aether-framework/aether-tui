package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for Frame: blank frames of every size, bounds checks, row text, the cursor withers,
 * equality and the string form.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class FrameTest {

    @NotNull
    private static final Style RED = Style.DEFAULT.withForeground(Color.indexed(1));

    @Test
    void blankDimensionsAndCells() {
        Frame frame = Frame.blank(3, 2);
        assertEquals(3, frame.width());
        assertEquals(2, frame.height());
        assertEquals(Optional.empty(), frame.cursor());
        for (int y = 0; y < 2; y++) {
            for (int x = 0; x < 3; x++) {
                assertEquals(Cell.BLANK, frame.cell(x, y));
            }
        }
        assertEquals("   ", frame.rowText(1));
    }

    @Test
    void blankRejectsNegative() {
        assertThrows(IllegalArgumentException.class, () -> Frame.blank(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> Frame.blank(0, -1));
    }

    @Test
    void zeroSizeAllowed() {
        Frame empty = Frame.blank(0, 0);
        assertEquals(0, empty.width());
        assertEquals(0, empty.height());
        Frame noColumns = Frame.blank(0, 5);
        assertEquals(0, noColumns.width());
        assertEquals(5, noColumns.height());
        assertEquals("", noColumns.rowText(4));
        Frame noRows = Frame.blank(5, 0);
        assertThrows(IndexOutOfBoundsException.class, () -> noRows.rowText(0));
    }

    @Test
    void cellOutOfBoundsThrows() {
        Frame frame = Frame.blank(3, 2);
        assertThrows(IndexOutOfBoundsException.class, () -> frame.cell(-1, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> frame.cell(3, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> frame.cell(0, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> frame.cell(0, -1));
        assertThrows(IndexOutOfBoundsException.class, () -> frame.rowText(2));
        assertThrows(IndexOutOfBoundsException.class, () -> frame.rowText(-1));
    }

    @Test
    void rowTextSkipsContinuations() {
        ScreenBuffer buffer = new ScreenBuffer(5, 1);
        buffer.putString(0, 0, "a\u6F22b", RED);
        Frame frame = buffer.toFrame();
        assertEquals("a\u6F22b ", frame.rowText(0));
        assertEquals(Cell.continuation(RED), frame.cell(2, 0));
    }

    @Test
    void withCursorInsideAndOutside() {
        Frame frame = Frame.blank(3, 2);
        Frame withCursor = frame.withCursor(new Position(2, 1));
        assertEquals(Optional.of(new Position(2, 1)), withCursor.cursor());
        assertEquals(Optional.empty(), frame.cursor());
        assertThrows(IllegalArgumentException.class, () -> frame.withCursor(new Position(3, 0)));
        assertThrows(IllegalArgumentException.class, () -> frame.withCursor(new Position(0, 2)));
        assertThrows(NullPointerException.class, () -> frame.withCursor(null));
    }

    @Test
    void withCursorOnZeroSizeRejected() {
        assertThrows(IllegalArgumentException.class, () -> Frame.blank(0, 0).withCursor(new Position(0, 0)));
        assertThrows(IllegalArgumentException.class, () -> Frame.blank(0, 5).withCursor(new Position(0, 0)));
        assertThrows(IllegalArgumentException.class, () -> Frame.blank(5, 0).withCursor(new Position(0, 0)));
    }

    @Test
    void withoutCursorClears() {
        Frame frame = Frame.blank(3, 2).withCursor(new Position(1, 1));
        Frame cleared = frame.withoutCursor();
        assertEquals(Optional.empty(), cleared.cursor());
        assertEquals(Frame.blank(3, 2), cleared);
    }

    @Test
    void equalsAndHashCodeByContentAndCursor() {
        ScreenBuffer first = new ScreenBuffer(3, 1);
        first.putString(0, 0, "ab", RED);
        ScreenBuffer second = new ScreenBuffer(3, 1);
        second.putString(0, 0, "ab", RED);

        assertEquals(first.toFrame(), second.toFrame());
        assertEquals(first.toFrame().hashCode(), second.toFrame().hashCode());

        assertNotEquals(first.toFrame(), second.toFrame().withCursor(new Position(0, 0)));
        assertNotEquals(first.toFrame(), Frame.blank(3, 1));
        assertNotEquals(Frame.blank(3, 1), Frame.blank(1, 3));
        assertNotEquals(Frame.blank(0, 1), Frame.blank(0, 2));
        assertNotEquals(Frame.blank(1, 1), "not a frame");
        assertEquals(Frame.blank(2, 2).withCursor(new Position(1, 1)),
                Frame.blank(2, 2).withCursor(new Position(1, 1)));
    }

    @Test
    void toStringHasNoCells() {
        assertEquals("Frame[width=3, height=2, cursor=Optional.empty]", Frame.blank(3, 2).toString());
        assertEquals("Frame[width=3, height=2, cursor=Optional[Position[x=1, y=0]]]",
                Frame.blank(3, 2).withCursor(new Position(1, 0)).toString());
    }
}
