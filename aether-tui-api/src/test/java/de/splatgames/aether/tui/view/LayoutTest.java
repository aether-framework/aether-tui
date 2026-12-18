package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Frame;
import de.splatgames.aether.tui.render.Position;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LayoutTest {

    private static void assertIae(@NotNull final String message, @NotNull final Executable call) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, call);
        assertEquals(message, e.getMessage());
    }

    private static void assertNpe(@NotNull final String message, @NotNull final Executable call) {
        NullPointerException e = assertThrows(NullPointerException.class, call);
        assertEquals(message, e.getMessage());
    }

    @NotNull
    private static Frame frame(@NotNull final String... rows) {
        ScreenBuffer buffer = new ScreenBuffer(rows[0].length(), rows.length);
        for (int y = 0; y < rows.length; y++) {
            buffer.putString(0, y, rows[y], Style.DEFAULT);
        }
        return buffer.toFrame();
    }

    @Test
    void offsetStart() {
        assertEquals(0, Layout.offset(10, 3, Align.START));
        assertEquals(0, Layout.offset(0, 0, Align.START));
        assertEquals(0, Layout.offset(3, 9, Align.START));
    }

    @Test
    void offsetCenterEvenAndOdd() {
        assertEquals(0, Layout.offset(0, 0, Align.CENTER));
        assertEquals(2, Layout.offset(7, 2, Align.CENTER));
        assertEquals(1, Layout.offset(6, 3, Align.CENTER));
        assertEquals(2, Layout.offset(6, 2, Align.CENTER));
        assertEquals(3, Layout.offset(6, 0, Align.CENTER));
        assertEquals(0, Layout.offset(5, 5, Align.CENTER));
    }

    @Test
    void offsetEnd() {
        assertEquals(7, Layout.offset(10, 3, Align.END));
        assertEquals(10, Layout.offset(10, 0, Align.END));
        assertEquals(0, Layout.offset(4, 4, Align.END));
    }

    @Test
    void offsetOversizedContentIsZero() {
        assertEquals(0, Layout.offset(5, 9, Align.END));
        assertEquals(0, Layout.offset(5, 9, Align.CENTER));
        assertEquals(0, Layout.offset(5, 6, Align.CENTER));
        assertEquals(0, Layout.offset(0, Integer.MAX_VALUE, Align.END));
    }

    @Test
    void offsetRejectsNegative() {
        assertIae("available must not be negative: -1", () -> Layout.offset(-1, 0, Align.START));
        assertIae("content must not be negative: -2", () -> Layout.offset(5, -2, Align.END));
        assertNpe("align", () -> Layout.offset(5, 2, null));
    }

    @Test
    void placeInsideAreaWithOrigin() {
        Region area = new Region(10, 5, 20, 4);
        assertEquals(new Region(10, 5, 6, 2), Layout.place(area, 6, 2, Align.START, Align.START));
        assertEquals(new Region(17, 6, 6, 2), Layout.place(area, 6, 2, Align.CENTER, Align.CENTER));
        assertEquals(new Region(24, 7, 6, 2), Layout.place(area, 6, 2, Align.END, Align.END));
        assertEquals(new Region(30, 9, 0, 0), Layout.place(area, 0, 0, Align.END, Align.END));
    }

    @Test
    void placeClipsExtentToArea() {
        assertEquals(new Region(10, 7, 20, 2), Layout.place(new Region(10, 5, 20, 4), 30, 2, Align.CENTER, Align.END));
        assertEquals(new Region(10, 5, 20, 4), Layout.place(new Region(10, 5, 20, 4), 30, 9, Align.END, Align.END));
        Region edge = new Region(Integer.MAX_VALUE - 4, 0, 4, 1);
        assertEquals(new Region(Integer.MAX_VALUE - 1, 0, 1, 1), Layout.place(edge, 1, 1, Align.END, Align.START));
        assertIae("contentWidth must not be negative: -1",
                () -> Layout.place(new Region(0, 0, 1, 1), -1, 0, Align.START, Align.START));
        assertIae("contentHeight must not be negative: -1",
                () -> Layout.place(new Region(0, 0, 1, 1), 0, -1, Align.START, Align.START));
    }

    @Test
    void centerDelegates() {
        assertEquals(new Region(20, 7, 40, 10), Layout.center(new Region(0, 0, 80, 24), 40, 10));
        assertEquals(new Region(3, 3, 1, 1), Layout.center(new Region(2, 2, 3, 3), 1, 1));
        assertEquals(new Region(2, 2, 3, 3), Layout.center(new Region(2, 2, 3, 3), 8, 8));
    }

    @Test
    void drawCenteredWritesFrameAndReturnsFootprint() {
        ScreenBuffer screen = new ScreenBuffer(10, 5);
        Region region = Layout.drawCentered(screen, frame("abcd", "efgh"));
        assertEquals(new Region(3, 1, 4, 2), region);
        Frame result = screen.toFrame();
        assertEquals("          ", result.rowText(0));
        assertEquals("   abcd   ", result.rowText(1));
        assertEquals("   efgh   ", result.rowText(2));
        assertEquals("          ", result.rowText(3));
    }

    @Test
    void drawEndEndOnSmallScreen() {
        ScreenBuffer screen = new ScreenBuffer(6, 3);
        Region region = Layout.draw(screen, frame("xy"), Align.END, Align.END);
        assertEquals(new Region(4, 2, 2, 1), region);
        assertEquals("    xy", screen.toFrame().rowText(2));
        ScreenBuffer other = new ScreenBuffer(6, 3);
        assertEquals(new Region(0, 0, 2, 1), Layout.draw(other, frame("xy"), Align.START, Align.START));
        assertEquals("xy    ", other.toFrame().rowText(0));
    }

    @Test
    void drawOversizedFrameClipsAtScreen() {
        ScreenBuffer wideContent = new ScreenBuffer(12, 2);
        wideContent.putString(0, 0, "abcdefghi漢", Style.DEFAULT);
        wideContent.putString(0, 1, "123456789012", Style.DEFAULT);
        ScreenBuffer screen = new ScreenBuffer(10, 5);
        Region region = Layout.drawCentered(screen, wideContent.toFrame());
        assertEquals(new Region(0, 1, 10, 2), region);
        Frame result = screen.toFrame();
        assertEquals("abcdefghi ", result.rowText(1));
        assertEquals(new Cell(" ", Style.DEFAULT), result.cell(9, 1));
        assertEquals("1234567890", result.rowText(2));
    }

    @Test
    void drawOnZeroSizedScreen() {
        ScreenBuffer screen = new ScreenBuffer(0, 0);
        assertEquals(new Region(0, 0, 0, 0), Layout.drawCentered(screen, frame("abc")));
        assertEquals(new Region(2, 2, 0, 0), Layout.drawCentered(new ScreenBuffer(4, 4), Frame.blank(0, 0)));
    }

    @Test
    void drawCopiesFrameCursor() {
        ScreenBuffer screen = new ScreenBuffer(10, 5);
        Frame content = frame("ab", "cd").withCursor(new Position(1, 1));
        Layout.drawCentered(screen, content);
        assertEquals(Optional.of(new Position(5, 2)), screen.cursor());
    }

    @Test
    void nullArgumentsThrow() {
        ScreenBuffer screen = new ScreenBuffer(1, 1);
        Frame content = Frame.blank(1, 1);
        Region area = new Region(0, 0, 1, 1);
        assertNpe("area", () -> Layout.place(null, 0, 0, Align.START, Align.START));
        assertNpe("horizontal", () -> Layout.place(area, 0, 0, null, Align.START));
        assertNpe("vertical", () -> Layout.place(area, 0, 0, Align.START, null));
        assertNpe("area", () -> Layout.center(null, 0, 0));
        assertNpe("screen", () -> Layout.draw(null, content, Align.START, Align.START));
        assertNpe("content", () -> Layout.draw(screen, null, Align.START, Align.START));
        assertNpe("horizontal", () -> Layout.draw(screen, content, null, Align.START));
        assertNpe("vertical", () -> Layout.draw(screen, content, Align.START, null));
        assertNpe("screen", () -> Layout.drawCentered(null, content));
        assertNpe("content", () -> Layout.drawCentered(screen, null));
    }
}
