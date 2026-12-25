package de.splatgames.aether.tui.examples.docs.tutorial.part1;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class TaskViewTest {

    private static final String DOWN = "\u001b[B";

    private final TaskList tasks = new TaskList(List.of(new Task("Buy milk", false),
            new Task("Call Ada", false), new Task("Water the plants", false)));

    private ProgramRun start(int columns, int rows) {
        ViewStack stack = new ViewStack();
        stack.push(new TaskView(tasks));
        return ProgramRun.start(stack, columns, rows);
    }

    @Test
    void spaceMarksTheSelectedTask() throws IOException {
        try (ProgramRun run = start(40, 7)) {
            assertEquals(Screens.expected("tutorial/part1/start.txt"), run.await("[ ] Buy milk"));
            run.type(DOWN + " ");
            assertEquals(Screens.expected("tutorial/part1/after-space.txt"), run.await("[x] Call Ada"));
            run.type("q");
            run.awaitEnd();
        }
    }

    @Test
    void controlCQuits() {
        try (ProgramRun run = start(40, 7)) {
            run.type("\u0003");
            run.awaitEnd();
        }
    }

    @Test
    void aSmallWindowCutsOff() {
        for (int rows = 1; rows < 7; rows++) {
            for (int columns : new int[] {1, 9, 40}) {
                try (ProgramRun run = start(columns, rows)) {
                    run.await(shown -> !shown.isBlank(), "a screen");
                    run.type("q");
                    run.awaitEnd();
                }
            }
        }
    }
}
