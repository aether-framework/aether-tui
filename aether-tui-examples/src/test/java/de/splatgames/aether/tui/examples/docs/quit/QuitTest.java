package de.splatgames.aether.tui.examples.docs.quit;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class QuitTest {

    private static final String CTRL_C = "\u0003";

    @ParameterizedTest
    @CsvSource({"y, true", "n, false", "'" + CTRL_C + "', false"})
    void asksWhenSomethingChanged(String answer, boolean saved) throws IOException {
        EditTasks program = new EditTasks(List.of("Buy milk"));
        try (ProgramRun run = ProgramRun.start(program, 50, 4)) {
            assertEquals(Screens.expected("quit/start.txt"), run.await("a: add"));
            run.type("aq");
            assertEquals(Screens.expected("quit/asking.txt"), run.await("Save the changes?"));
            run.type("x");
            run.await("a: add");
            run.type(CTRL_C);
            run.await("Save the changes?");
            run.type(answer);
            run.awaitEnd();
            assertEquals(saved, program.save());
        }
    }

    @Test
    void quitsAtOnceWithoutChanges() {
        EditTasks program = new EditTasks(List.of("Buy milk"));
        try (ProgramRun run = ProgramRun.start(program, 50, 4)) {
            run.type("q");
            run.awaitEnd();
            assertFalse(program.save());
        }
    }

    @Test
    void controlCQuitsAroundAnyProgram() {
        ExternalEditor inside = new ExternalEditor(List.of("Buy milk"));
        try (ProgramRun run = ProgramRun.start(new QuitOnControlC(inside), 50, 4)) {
            run.await("Buy milk");
            run.type(CTRL_C);
            run.awaitEnd();
        }
    }
}
