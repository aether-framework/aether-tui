package de.splatgames.aether.tui.examples.docs.longtext;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.view.Region;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class LongTextTest {

    private static final String HELP = """
            Space marks a task as done.
            Type a title and press Enter to add a task.
            Delete removes a task.""";

    @Test
    void splitsAtSpacesAndByColumns() {
        assertEquals(List.of("Buy milk"), Wrap.lines("Buy milk", 8));
        assertEquals(List.of("Buy", "milk"), Wrap.lines("Buy milk", 7));
        assertEquals(List.of("Buy", "milk"), Wrap.lines("Buy milk", 4));
        assertEquals(List.of("Buy", "mil", "k"), Wrap.lines("Buy milk", 3));
        assertEquals(List.of("\u4EFB", "\u52A1"), Wrap.lines("\u4EFB\u52A1", 3));
        assertEquals(List.of("a    b"), Wrap.lines("a\tb", 6));
        assertEquals(List.of(""), Wrap.lines("", 5));
        assertEquals(List.of(""), Wrap.lines("Buy", 0));
        assertEquals(List.of("  Buy"), Wrap.lines("  Buy", 5));
    }

    @Test
    void scrollsAndFollowsTheEnd() throws IOException {
        try (ProgramRun run = ProgramRun.start(new ShowHelp(HELP), 24, 4)) {
            assertEquals(Screens.expected("longtext/end.txt"), run.await("Delete"));
            run.type("\u001b[H");
            assertEquals(Screens.expected("longtext/start.txt"), run.await("Space marks"));
            assertTrue(run.loop().post(new ShowHelp.NewLine("Escape closes this help.")));
            run.type("\u001b[F");
            run.await("Escape closes");
            assertTrue(run.loop().post(new ShowHelp.NewLine("One more")));
            run.await("One more");
            run.terminal().resize(50, 4);
            run.await("Type a title and press Enter to add a task.\n");
            run.type("q");
            run.awaitEnd();
        }
    }

    @Test
    void keepsTheLastThousandLinesAndThePosition() {
        ScrollText text = new ScrollText();
        for (int line = 0; line < 1_000; line++) {
            text.add("line " + line);
        }
        assertEquals("line 998\nline 999\n", draw(text, 20));
        assertTrue(text.handleKey(new KeyEvent.SpecialKey(SpecialKeyType.PAGE_UP, Modifiers.NONE)));
        assertEquals("line 997\nline 998\n", draw(text, 20));
        text.add("line 1000");
        assertEquals("line 997\nline 998\n", draw(text, 20));
        assertEquals("line\n997\n", draw(text, 6));
        text.handleKey(new KeyEvent.SpecialKey(SpecialKeyType.HOME, Modifiers.NONE));
        assertEquals("line 1\nline 2\n", draw(text, 20));
        assertFalse(text.handleKey(new KeyEvent.SpecialKey(SpecialKeyType.HOME, Modifiers.SHIFT)));
        for (int size = 0; size < 4; size++) {
            int columns = size;
            Screens.draw(size, size, screen ->
                    text.render(screen, new Region(0, 0, columns, columns), Style.DEFAULT));
        }
    }

    private static String draw(ScrollText text, int columns) {
        return Screens.draw(columns, 2,
                screen -> text.render(screen, new Region(0, 0, columns, 2), Style.DEFAULT));
    }
}
