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

    private static final String LOG = """
            10:02 Loaded 3 tasks from tasks.txt
            10:05 Added: Water the plants
            10:07 Saved tasks.txt""";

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
        assertEquals(List.of("  very", "longwo", "rd"), Wrap.lines("  verylongword", 6));
        assertEquals(List.of("Buy"), Wrap.lines("Buy   ", 3));
        assertEquals(List.of("   "), Wrap.lines("     ", 3));
    }

    @Test
    void scrollsAndFollowsTheEnd() throws IOException {
        try (ProgramRun run = ProgramRun.start(new ShowLog(LOG), 24, 4)) {
            assertEquals(Screens.expected("longtext/end.txt"), run.await("Saved"));
            run.type("\u001b[H");
            assertEquals(Screens.expected("longtext/start.txt"), run.await("Loaded"));
            assertTrue(run.loop().post(new ShowLog.NewLine("10:08 Added: Call Ada")));
            run.type("\u001b[F");
            run.await("Call Ada");
            assertTrue(run.loop().post(new ShowLog.NewLine("One more")));
            run.await("One more");
            run.terminal().resize(50, 4);
            run.await("10:05 Added: Water the plants\n");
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

    @Test
    void newLinesDoNotMoveTheTextInsideALongLine() {
        ScrollText text = new ScrollText();
        text.add("first");
        text.add("aaaa bbbb cccc dddd eeee ffff gggg");
        text.add("last");
        assertEquals("gggg\nlast\n", draw(text, 5));
        text.handleKey(new KeyEvent.SpecialKey(SpecialKeyType.UP, Modifiers.NONE));
        text.handleKey(new KeyEvent.SpecialKey(SpecialKeyType.UP, Modifiers.NONE));
        assertEquals("eeee\nffff\n", draw(text, 5));
        text.add("new");
        assertEquals("eeee\nffff\n", draw(text, 5));
        assertEquals("aaaa bbbb cccc dddd eeee ffff gggg\nlast\n", draw(text, 40));
    }

    private static String draw(ScrollText text, int columns) {
        return Screens.draw(columns, 2,
                screen -> text.render(screen, new Region(0, 0, columns, 2), Style.DEFAULT));
    }
}
