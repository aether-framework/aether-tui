package de.splatgames.aether.tui.examples.docs.testing;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// @start region="test-a-program-imports"
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertFalse;
// @end

final class TaskProgramTest {

    // @start region="test-a-program-keys"
    private static final String DOWN = "\u001b[B";
    private static final String CTRL_C = "\u0003";

    @Test
    void marksATaskAndQuits() {
        ViewStack program = new ViewStack();
        program.push(new TaskView(() -> List.of("Buy milk", "Call Ada")));

        try (ProgramRun run = ProgramRun.start(program, 40, 6)) {
            run.await("[ ] Call Ada");
            run.type(DOWN + " ");
            run.await("[x] Call Ada");

            run.type(CTRL_C);
            run.awaitEnd();
            assertFalse(run.terminal().isRaw());
        }
    }
    // @end

    // @start region="test-a-program-background"
    @Test
    void showsThatTheTasksAreLoading() {
        var file = new CompletableFuture<List<String>>();
        ViewStack program = new ViewStack();
        program.push(new TaskView(file::get));

        try (ProgramRun run = ProgramRun.start(program, 40, 6)) {
            run.await("Loading");
            file.complete(List.of("Buy milk"));
            run.await("[ ] Buy milk");
        }
    }
    // @end

    // @start region="test-a-program-resize"
    @Test
    void cutsTheTitlesAfterTheWindowGotSmaller() {
        ViewStack program = new ViewStack();
        program.push(new TaskView(() -> List.of("Water the plants")));

        try (ProgramRun run = ProgramRun.start(program, 40, 6)) {
            run.await("[ ] Water the plants");
            run.terminal().resize(9, 6);
            run.await(screen -> screen.startsWith("[ ] Water\n"), "a cut title");
        }
    }
    // @end

    @Test
    void theEndRestoresTheScreenAndTheCursor() {
        ViewStack program = new ViewStack();
        program.push(new TaskView(List::of));
        try (ProgramRun run = ProgramRun.start(program, 40, 6)) {
            run.await("Space: done");
            assertTrue(run.terminal().isRaw());
            run.type(CTRL_C);
            run.awaitEnd();
            assertTrue(run.terminal().written().endsWith("\u001b[?1049l\u001b[?25h"));
        }
    }

    @Test
    void anExceptionOfTheProgramFailsTheTest() {
        ViewStack program = new ViewStack();
        program.push(new TaskView(() -> {
            throw new AssertionError("broken work");
        }));
        try (ProgramRun run = ProgramRun.start(program, 40, 6)) {
            var failed = assertThrows(AssertionError.class, run::awaitEnd);
            assertTrue(failed.getCause() instanceof AssertionError, String.valueOf(failed.getCause()));
        }
    }
}
