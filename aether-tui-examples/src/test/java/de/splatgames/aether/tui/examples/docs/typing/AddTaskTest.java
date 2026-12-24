package de.splatgames.aether.tui.examples.docs.typing;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class AddTaskTest {

    private static ProgramRun start(int columns, int rows) {
        ViewStack views = new ViewStack();
        views.push(new AddTask());
        return ProgramRun.start(views, columns, rows);
    }

    @Test
    void addsATaskAndClearsTheField() throws IOException {
        try (ProgramRun run = start(40, 4)) {
            assertEquals(Screens.expected("typing/empty.txt"), run.await("What is"));
            run.type("Buy milk");
            run.await("New task: Buy milk");
            run.type("\r");
            assertEquals(Screens.expected("typing/added.txt"), run.await("- Buy milk"));
            run.type("\r");
            assertEquals(Screens.expected("typing/problem.txt"), run.await("Type a title"));
            run.type("B");
            assertFalse(run.await("New task: B").contains("Type a title"));
            run.type("uy milk\r");
            run.await("exists already");
            run.type("\u0003");
            run.awaitEnd();
        }
    }

    @Test
    void aLongTextScrollsInTheField() throws IOException {
        try (ProgramRun run = start(24, 2)) {
            run.type("Water the plants on the balcony");
            assertEquals(Screens.expected("typing/long.txt"), run.await("balcony"));
        }
    }

    @Test
    void aPasteBecomesOneLine() {
        try (ProgramRun run = start(40, 2)) {
            run.type("\u001b[200~Buy milk\r\nCall\tAda\u001b[31m\u001b[201~");
            run.await("New task: Buy milk Call Ada[31m");
        }
    }

    @Test
    void aNarrowWindowDoesNotFail() {
        for (int columns = 0; columns < 12; columns++) {
            try (ProgramRun run = start(columns, 1)) {
                run.type("Buy\r\u0003");
                run.awaitEnd();
            }
        }
    }
}
