package de.splatgames.aether.tui.examples.docs.example;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.examples.docs.tutorial.part5.TaskCommands;
import de.splatgames.aether.tui.examples.docs.tutorial.part5.TaskFile;
import de.splatgames.aether.tui.examples.docs.tutorial.part5.TaskList;
import de.splatgames.aether.tui.examples.docs.tutorial.part5.TaskView;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/** Runs the finished program of the tutorial as the page about the example shows it. */
final class TasksExampleTest {

    private static final String TAB = "\t";
    private static final String CTRL_C = "\u0003";

    @Test
    void theSameCommandsWorkInTheShellAndInTheProgram(@TempDir Path folder) throws Exception {
        Path path = folder.resolve("tasks.txt");
        Files.copy(TasksExampleTest.class.getResourceAsStream(
                "/de/splatgames/aether/tui/examples/docs/example/tasks.txt"), path);
        TaskFile file = new TaskFile(path);

        TaskList tasks = new TaskList();
        tasks.load(file.read());
        ByteArrayOutputStream shell = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(shell, true, StandardCharsets.UTF_8);
        for (List<String> args : List.of(List.of("done", "1"), List.of("list"))) {
            Cmd effect = TaskCommands.create(tasks, out::println).execute(args, out, out);
            assertInstanceOf(Cmd.None.class, effect);
        }
        assertEquals(Screens.expected("example/shell.txt"),
                shell.toString(StandardCharsets.UTF_8).replace(System.lineSeparator(), "\n"));
        file.write(tasks.all());

        TaskList shown = new TaskList();
        ViewStack stack = new ViewStack();
        stack.push(new TaskView(shown, file::read));
        try (ProgramRun run = ProgramRun.start(stack, 50, 8)) {
            assertEquals(Screens.expected("example/screen.txt"), run.await("[x] Buy milk"));
            run.type(TAB + "/add Water the plants\r");
            assertEquals(Screens.expected("example/after-command.txt"), run.await("Added task 3"));
            run.type(TAB + "d");
            assertEquals(Screens.expected("example/dialog.txt"), run.await("Delete "));
            run.type("n" + CTRL_C);
            run.awaitEnd();
            assertEquals(3, shown.all().size());
        }
    }
}
