package de.splatgames.aether.tui.examples.docs.untrusted;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.widgets.ListWidget;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class UntrustedTest {

    private static final String PASTE = "\u001b[200~%s\u001b[201~";

    private static void drawFileName(ScreenBuffer screen, Style style) {
        // @start region="show-text-you-do-not-trust-draw"
        String fileName = "notes\u001b[31m\t2026.txt";
        screen.putString(0, 0, fileName, style);
        // @end
    }

    @Test
    void aFileNameStaysText() throws IOException {
        assertEquals(Screens.expected("untrusted/file-name.txt"),
                Screens.draw(30, 1, screen -> drawFileName(screen, Style.DEFAULT)));
        assertEquals("notes\uFFFD[31m\uFFFD2026.txt", PlainText.clean("notes\u001b[31m\t2026.txt", 60));
    }

    /** The end of the page: a widget leaves the control character out. */
    @Test
    void aWidgetLeavesControlCharactersOut() {
        ListWidget<String> list = new ListWidget<>(name -> name);
        list.setItems(List.of("Buy \u001b[31mmilk"));
        assertEquals("Buy [31mmilk\n", Screens.draw(20, 1,
                screen -> list.render(screen, new Region(0, 0, 20, 1), Theme.dark())));
    }

    @Test
    void cleansAndLimitsText() {
        assertEquals("Buy", PlainText.clean("Buy milk", 3));
        assertEquals("a\uFFFDb\uFFFDc", PlainText.clean("a\nb\u2028c", 10));
        assertEquals("\uFFFD", PlainText.clean("\uD83D", 10));
        assertEquals("\u4EFB\u52A1 \uD83D\uDE00", PlainText.clean("\u4EFB\u52A1 \uD83D\uDE00", 10));
        assertEquals("", PlainText.clean("", 10));
        for (int character = 0x202A; character <= 0x2069; character++) {
            boolean replaced = character <= 0x202E || character >= 0x2066;
            assertEquals(replaced ? "\uFFFD" : Character.toString(character),
                    PlainText.clean(Character.toString(character), 1));
        }
    }

    @Test
    void aPasteIsAddedAfterEnter() throws IOException {
        PasteTasks program = new PasteTasks();
        try (ProgramRun run = ProgramRun.start(program, 42, 4)) {
            run.type(PASTE.formatted("Buy milk\r\rCall\tAda\r"));
            assertEquals(Screens.expected("untrusted/paste-before.txt"), run.await("add these 2"));
            run.type("\r");
            assertEquals(Screens.expected("untrusted/paste-after.txt"), run.await("2 added"));
            run.type("\u0003");
            run.awaitEnd();
        }
        assertEquals(List.of("Buy milk", "Call\uFFFDAda"), program.tasks());
    }

    @Test
    void escapeDiscardsThePaste() {
        PasteTasks program = new PasteTasks();
        try (ProgramRun run = ProgramRun.start(program, 42, 4)) {
            run.type(PASTE.formatted("Buy milk\rCall Ada"));
            run.await("Escape: discard");
            run.type("\u001b");
            run.await("Nothing added");
            run.type("\r\u0003");
            run.awaitEnd();
        }
        assertEquals(List.of(), program.tasks());
    }

    @Test
    void aPasteWithoutTextChangesNothing() {
        PasteTasks program = new PasteTasks();
        try (ProgramRun run = ProgramRun.start(program, 42, 4)) {
            run.type(PASTE.formatted("Buy milk") + PASTE.formatted(" \r\r") + "\r");
            run.await("1 added");
            run.type("\u0003");
            run.awaitEnd();
        }
        assertEquals(List.of("Buy milk"), program.tasks());
    }

    @Test
    void aPasteWithTooManyLinesIsRefused() {
        PasteTasks program = new PasteTasks();
        try (ProgramRun run = ProgramRun.start(program, 42, 4)) {
            run.type(PASTE.formatted("task\r".repeat(21)));
            run.await("At most 20 tasks at once");
            run.type("\r\u0003");
            run.awaitEnd();
        }
        assertEquals(List.of(), program.tasks());
    }
}
