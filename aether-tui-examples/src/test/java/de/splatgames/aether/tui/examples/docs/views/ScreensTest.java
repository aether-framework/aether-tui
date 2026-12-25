package de.splatgames.aether.tui.examples.docs.views;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class ScreensTest {

    private static final String F2 = "\u001bOQ";
    private static final String ESCAPE = "\u001b";
    private static final String RIGHT = "\u001b[C";
    private static final String CTRL_C = "\u0003";

    private static ProgramRun start(View view, int columns) {
        ViewStack stack = new ViewStack();
        stack.push(view);
        return ProgramRun.start(stack, columns, 4);
    }

    @Test
    void theListFollowsTheSettings() throws IOException {
        try (ProgramRun run = start(new HomeView(), 30)) {
            run.await("[x] Call Ada");
            run.type(F2);
            run.await("[x] Show done tasks");
            run.type(" ");
            assertEquals(Screens.expected("views/screens-settings.txt"), run.await("[ ] Show done tasks"));
            run.type(ESCAPE);
            assertEquals(Screens.expected("views/screens-home.txt"), run.await("Buy milk"));
            run.type(F2);
            run.await("[ ] Show done tasks");
            run.type(CTRL_C);
            run.awaitEnd();
        }
    }

    @Test
    void theNextTabShowsItsOwnList() throws IOException {
        try (ProgramRun run = start(new TabsView(), 30)) {
            assertEquals(Screens.expected("views/tabs-open.txt"), run.await("Buy milk"));
            run.type(RIGHT);
            assertEquals(Screens.expected("views/tabs-done.txt"), run.await("Call Ada"));
            assertFalse(run.screen().contains("Buy milk"));
            run.type(RIGHT + CTRL_C);
            run.awaitEnd();
        }
    }

    @Test
    void theSelectedTabStaysVisibleInANarrowWindow() {
        try (ProgramRun run = start(new TabsView(), 8)) {
            run.await("Open");
            run.type(RIGHT);
            run.await(shown -> shown.startsWith(" Done"), "' Done' first");
        }
    }
}
