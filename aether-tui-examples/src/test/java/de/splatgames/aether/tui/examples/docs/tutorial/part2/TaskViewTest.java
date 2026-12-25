package de.splatgames.aether.tui.examples.docs.tutorial.part2;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class TaskViewTest {

    private final TaskList tasks = new TaskList(List.of(new Task("Buy milk", false),
            new Task("Call Ada", false), new Task("Water the plants", false)));

    private static ProgramRun start(View view) {
        ViewStack stack = new ViewStack();
        stack.push(view);
        return ProgramRun.start(stack, 40, 8);
    }

    @Test
    void theFieldTakesLettersAndSpaces() throws IOException {
        try (ProgramRun run = start(new TaskView(tasks))) {
            run.await("q: quit");
            run.type("\tBuy quinoa");
            assertEquals(Screens.expected("tutorial/part2/typed.txt"), run.await("+ Buy quinoa"));
            run.type("\r");
            assertEquals(Screens.expected("tutorial/part2/added.txt"), run.await("[ ] Buy quinoa"));
            run.type("\t ");
            run.await("[x] Buy quinoa");
            run.type("q");
            run.awaitEnd();
        }
    }

    @Test
    void anEmptyTitleAddsNothing() {
        try (ProgramRun run = start(new TaskView(tasks))) {
            run.type("\t   \rx");
            run.await("+ x");
            assertEquals(3, tasks.all().size());
            run.type("\u0003");
            run.awaitEnd();
        }
    }

    @Test
    void aPastedTextIsOneTask() {
        try (ProgramRun run = start(new TaskView(tasks))) {
            run.type("\t\u001b[200~Buy bread\nand jam\u001b[201~\r");
            run.await("[ ] Buy bread and jam");
        }
    }

    @Test
    void withoutTheQuestionForTheFocusTheListTakesTheKeys() throws IOException {
        var list = new de.splatgames.aether.tui.examples.docs.tutorial.part2.first.TaskList(List.of(
                new de.splatgames.aether.tui.examples.docs.tutorial.part2.first.Task("Buy milk", false),
                new de.splatgames.aether.tui.examples.docs.tutorial.part2.first.Task("Call Ada", false),
                new de.splatgames.aether.tui.examples.docs.tutorial.part2.first.Task("Water the plants", false)));
        try (ProgramRun run = start(
                new de.splatgames.aether.tui.examples.docs.tutorial.part2.first.TaskView(list))) {
            run.type("\tBuy ");
            assertEquals(Screens.expected("tutorial/part2/space-taken.txt"), run.await("[x] Buy milk"));
            run.type("q");
            run.awaitEnd();
        }
    }
}
