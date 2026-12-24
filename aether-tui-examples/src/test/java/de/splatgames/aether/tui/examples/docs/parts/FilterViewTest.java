package de.splatgames.aether.tui.examples.docs.parts;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.examples.docs.parts.PickView.Task;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class FilterViewTest {

    private static final String BACKSPACE = "\u007f";
    private static final List<Task> TASKS = List.of(new Task(1, "Buy milk", false),
            new Task(2, "Call Ada", false), new Task(3, "Buy bread", false));

    private static ProgramRun start() {
        ViewStack stack = new ViewStack();
        stack.push(new FilterView(TASKS));
        return ProgramRun.start(stack, 30, 5);
    }

    @Test
    void enterMarksTheTaskThatIsShown() throws IOException {
        try (ProgramRun run = start()) {
            run.await("Call Ada");
            run.type("ada");
            assertEquals(Screens.expected("parts/filter-typed.txt"),
                    run.await(shown -> !shown.contains("Buy"), "only Ada"));
            run.type("\t\r");
            run.await("[x] Call Ada");
            run.type("\t" + BACKSPACE.repeat(3));
            assertEquals(Screens.expected("parts/filter-cleared.txt"), run.await("Buy bread"));
        }
    }

    @Test
    void theSelectionStaysOnTheTask() {
        try (ProgramRun run = start()) {
            run.await("Buy bread");
            run.type("\t\u001b[F\tbuy");
            run.await(shown -> !shown.contains("Ada"), "both Buy tasks");
            run.type("\t\r");
            run.await("[x] Buy bread");
        }
    }

    @Test
    void sayThatNothingMatches() {
        try (ProgramRun run = start()) {
            run.type("zzz\t\r");
            run.await("No task matches");
            run.type("\u0003");
            run.awaitEnd();
        }
    }
}
