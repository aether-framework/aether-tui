package de.splatgames.aether.tui.examples.docs.tutorial.part5;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class CommandsTest {

    @TempDir
    private Path folder;
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    private int shell(String... args) throws IOException {
        out.reset();
        err.reset();
        return Tasks.runCommand(new TaskFile(folder.resolve("tasks.txt")), List.of(args),
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    private static String text(ByteArrayOutputStream bytes) {
        return bytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    void runsFromTheShell() throws IOException {
        assertEquals(0, shell("list"));
        assertEquals("", text(out));
        assertFalse(Files.exists(folder.resolve("tasks.txt")));
        assertEquals(0, shell("add", "Buy", "milk"));
        assertEquals("Added task 1\n", text(out));
        assertEquals(0, shell("add", "Call Ada"));
        assertEquals(0, shell("done", "1"));
        assertEquals("Task 1 is done\n", text(out));
        assertEquals(0, shell("list"));
        assertEquals(Screens.expected("tutorial/part5/list-output.txt"), text(out));
    }

    @Test
    void aWrongCommandChangesNothing() throws IOException {
        assertEquals(2, shell("done", "7"));
        assertEquals("Error: there is no task 7\n", text(err));
        assertEquals("", text(out));
        assertEquals(2, shell("add", ""));
        assertEquals("Error: the title is empty\n", text(err));
        assertEquals(2, shell("a\u001b[2Jb\nc".repeat(90)));
        assertEquals("Error: ".length() + 200 + 1, text(err).length());
        assertFalse(text(err).contains("\u001b"));
        assertEquals(1, text(err).lines().count());
        assertEquals(2, shell("remove"));
        assertEquals("Error: unknown command 'remove'\n", text(err));
        assertFalse(Files.exists(folder.resolve("tasks.txt")));
    }

    @Test
    void answersOnlyAfterTheFileIsWritten() throws IOException {
        Files.createDirectory(folder.resolve("tasks.txt.new"));
        assertThrows(IOException.class, () -> shell("add", "Buy milk"));
        assertEquals("", text(out));
        assertFalse(Files.exists(folder.resolve("tasks.txt")));
    }

    @Test
    void runsInTheProgram() throws IOException {
        TaskList tasks = new TaskList();
        ViewStack stack = new ViewStack();
        stack.push(new TaskView(tasks, () -> List.of(new Task("Buy milk", true), new Task("Call Ada", false))));
        try (ProgramRun run = ProgramRun.start(stack, 46, 8)) {
            run.await("Call Ada");
            run.type("\t/add Water the plants");
            assertEquals(Screens.expected("tutorial/part5/typed.txt"), run.await("+ /add Water the plants"));
            run.type("\r");
            assertEquals(Screens.expected("tutorial/part5/added.txt"), run.await("Added task 3"));
            run.type("/done 7\r");
            run.await(shown -> shown.contains("+ /done 7") && shown.contains("Error: there is no task 7"), "an error");
            run.type("\u0015/list\r");
            run.await("2 of 3 tasks are open");
            run.type("/add don't forget\r");
            run.await("Error: unterminated quote");
            run.type("\u0015/add \"don't forget\"\r");
            run.await("[ ] don't forget");
            run.type("/add -- -x\r");
            run.await("[ ] -x");
        }
    }
}
