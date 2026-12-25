package de.splatgames.aether.tui.examples.docs.drawing;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.render.Color;
import de.splatgames.aether.tui.render.Position;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.TextWidth;
import de.splatgames.aether.tui.render.Theme;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class DrawingTest {

    private static final String FAMILY = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67";

    @Test
    void drawsTheBox() throws IOException {
        try (ProgramRun run = ProgramRun.start(new DrawTasks(), 30, 7)) {
            assertEquals(Screens.expected("drawing/box.txt"), run.await("quit"));
            run.type("q");
            run.awaitEnd();
        }
    }

    @Test
    void cutsTheBoxAtTheEdge() throws IOException {
        assertEquals(Screens.expected("drawing/box-narrow.txt"), Screens.draw(14, 7, new DrawTasks()::render));
        for (int size = 0; size < 6; size++) {
            Screens.draw(size, size, new DrawTasks()::render);
        }
    }

    @Test
    void theAccentIsOnlyBehindTheTitle() {
        Screens.draw(30, 7, screen -> {
            new DrawTasks().render(screen);
            assertEquals(Theme.dark().accent(), screen.get(6, 0).style().foreground());
            assertEquals(Theme.dark().background(), screen.get(29, 6).style().background());
        });
    }

    @Test
    void showsTheCursorBehindTheText() {
        ScreenBuffer screen = new ScreenBuffer(8, 1);
        DrawTasks.drawPrompt(screen, 0, "milk", Style.DEFAULT);
        assertEquals(Optional.of(new Position(6, 0)), screen.cursor());
        screen.clear();
        DrawTasks.drawPrompt(screen, 0, "long text", Style.DEFAULT);
        assertEquals(Optional.empty(), screen.cursor());
        assertThrows(IllegalArgumentException.class, () -> screen.setCursor(new Position(8, 0)));
    }

    @Test
    void clipsTextAndReturnsTheColumnAfterIt() {
        ScreenBuffer screen = new ScreenBuffer(6, 2);
        assertEquals(15, screen.putString(0, 0, "Buy some coffee", Style.DEFAULT));
        assertEquals(5, screen.putString(-3, 1, "Buy milk", Style.DEFAULT));
        assertEquals("Buy so\n milk\n", Screens.text(screen.toFrame()));
        assertEquals(8, screen.putString(0, 7, "Buy milk", Style.DEFAULT));
        assertEquals(Color.DEFAULT, screen.get(0, 0).style().background());
    }

    @Test
    void aControlCharacterIsReplaced() {
        assertEquals("one\uFFFDtwo\uFFFDthree\n", Screens.draw(20, 1,
                screen -> screen.putString(0, 0, "one\ttwo\nthree", Style.DEFAULT)));
    }

    /** The table of the page about widths. */
    @Test
    void measuresText() {
        assertWidth("Tasks", 5, 5);
        assertWidth("caf\u00E9", 4, 4);
        assertWidth("cafe\u0301", 5, 4);
        assertWidth("\u4EFB\u52A1", 2, 4);
        assertWidth("\uD83D\uDE00", 2, 2);
        assertWidth(FAMILY, 8, 2);
        assertWidth("\u2764\uFE0F", 2, 1);
        assertWidth("a\tb", 3, 3);
    }

    private static void assertWidth(String text, int length, int columns) {
        assertEquals(length, text.length());
        assertEquals(columns, TextWidth.of(text));
    }

    @Test
    void cutsAndPadsByColumns() {
        assertEquals("Buy m", Columns.cut("Buy milk", 5));
        assertEquals("\u4EFB", Columns.cut("\u4EFB\u52A1", 3));
        assertEquals("\u4EFB ", Columns.pad("\u4EFB\u52A1", 3));
        assertEquals("cafe\u0301", Columns.cut("cafe\u0301s", 4));
        assertEquals(FAMILY + " ", Columns.pad(FAMILY, 3));
        assertEquals("", Columns.cut("\u4EFB", 1));
        assertEquals("", Columns.pad("Buy milk", 0));
        assertEquals("Tasks     ", Columns.pad("Tasks", 10));
    }

    @Test
    void aWideCharacterInTheLastColumnBecomesASpace() {
        assertEquals("ab\n", Screens.draw(3, 1,
                screen -> assertEquals(4, screen.putString(0, 0, "ab\u4EFB", Style.DEFAULT))));
    }

    @Test
    void columnsLineUp() throws IOException {
        List<TwoColumns.Task> tasks = List.of(
                new TwoColumns.Task("Buy milk", "Mon"),
                new TwoColumns.Task("Cafe\u0301 with Ada", "Tue"),
                new TwoColumns.Task("Water plants", "Wed"));
        assertEquals(Screens.expected("drawing/by-length.txt"), Screens.draw(24, 3,
                screen -> TwoColumns.drawByLength(screen, tasks, Style.DEFAULT)));
        assertEquals(Screens.expected("drawing/by-columns.txt"), Screens.draw(24, 3,
                screen -> TwoColumns.drawByColumns(screen, tasks, Style.DEFAULT)));
    }
}
