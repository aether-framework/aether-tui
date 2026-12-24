package de.splatgames.aether.tui.examples.docs.start;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TasksTest {

    private static final String DOWN = "\u001b[B";
    private static final String CTRL_C = "\u0003";

    @Test
    void spaceMarksTheSelectedTask() throws IOException {
        try (ProgramRun run = ProgramRun.start(new Tasks(), 40, 8)) {
            assertEquals(Screens.expected("start/first-screen.txt"), run.await("> [ ] Buy milk"));
            assertTrue(run.terminal().isRaw());
            run.type(DOWN + " ");
            assertEquals(Screens.expected("start/after-space.txt"), run.await("> [x] Call Ada"));
            run.type("q");
            run.awaitEnd();
            assertFalse(run.terminal().isRaw());
        }
    }

    @Test
    void controlCQuits() {
        try (ProgramRun run = ProgramRun.start(new Tasks(), 40, 8)) {
            run.type(CTRL_C);
            run.awaitEnd();
        }
    }

    @Test
    void theSelectionStopsAtTheLastTask() {
        try (ProgramRun run = ProgramRun.start(new Tasks(), 40, 8)) {
            run.type(DOWN.repeat(5) + " ");
            run.await("> [x] Water the plants");
        }
    }

    @Test
    void drawsWithoutAnEventLoop() throws IOException {
        assertEquals(Screens.expected("start/first-screen.txt"), Screens.draw(40, 8, new Tasks()::render));
    }
}
