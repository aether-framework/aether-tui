package de.splatgames.aether.tui.examples.docs.tutorial.part3;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class ConfirmDialogTest {

    private static final String DOWN = "\u001b[B";

    private final TaskList tasks = new TaskList(List.of(new Task("Buy milk", false),
            new Task("Call Ada", false), new Task("Water the plants", false)));

    private ProgramRun start(int columns, int rows) {
        ViewStack stack = new ViewStack();
        stack.push(new TaskView(tasks));
        return ProgramRun.start(stack, columns, rows);
    }

    @Test
    void yesDeletesTheTask() throws IOException {
        try (ProgramRun run = start(46, 8)) {
            run.type(DOWN + "d");
            assertEquals(Screens.expected("tutorial/part3/question.txt"), run.await("n: keep"));
            run.type("dq y");
            assertEquals(Screens.expected("tutorial/part3/deleted.txt"),
                    run.await(shown -> !shown.contains("Ada"), "the list without the task"));
            run.type("q");
            run.awaitEnd();
        }
    }

    @Test
    void noAndEscapeKeepIt() {
        for (String key : List.of("n", "\u001b")) {
            try (ProgramRun run = start(46, 8)) {
                run.type("d");
                run.await("n: keep");
                run.type(key);
                run.await(shown -> !shown.contains("n: keep"), "no question");
                assertEquals(3, tasks.all().size());
            }
        }
    }

    @Test
    void controlCQuitsUnderTheQuestion() {
        try (ProgramRun run = start(46, 8)) {
            run.type("d\u0003");
            run.awaitEnd();
        }
    }

    @Test
    void anEmptyListAsksNothing() {
        try (ProgramRun run = start(46, 8)) {
            run.type("dydydyd\tx");
            run.await("+ x");
            assertEquals(List.of(), tasks.all());
        }
    }

    @Test
    void aLongQuestionIsCutOff() {
        try (ProgramRun run = start(16, 3)) {
            run.type("\t" + "long ".repeat(20) + "\r\td");
            run.await("Delete");
            run.type("y");
            run.await(shown -> !shown.contains("Delete"), "no question");
            assertEquals(3, tasks.all().size());
        }
    }
}
