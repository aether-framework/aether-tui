package de.splatgames.aether.tui.examples.docs.logging;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.examples.docs.harness.MemoryTerminal;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class LoggedTasksTest {

    private static final Logger ROOT = Logger.getLogger("");

    @TempDir
    private Path folder;
    private List<Handler> before = List.of();

    @BeforeEach
    void keepTheHandlers() {
        before = List.of(ROOT.getHandlers());
    }

    @AfterEach
    void putTheHandlersBack() {
        for (Handler handler : ROOT.getHandlers()) {
            ROOT.removeHandler(handler);
            if (!before.contains(handler)) {
                handler.close();
            }
        }
        before.forEach(ROOT::addHandler);
    }

    @Test
    void theReasonOfAFailureIsInTheFile() throws IOException {
        Path log = folder.resolve("tasks.log");
        LoggedTasks.logTo(log.toString());
        try (ProgramRun run = ProgramRun.start(new LoggedTasks(folder.resolve("tasks.txt")), 60, 3)) {
            run.await("Cannot load the tasks. Details: tasks.log");
            run.type("\u0003");
            run.awaitEnd();
        }
        String written = Files.readString(log);
        assertTrue(written.contains("cannot load the tasks"), written);
        assertTrue(written.contains("java.nio.file.NoSuchFileException"), written);
    }

    @Test
    void aGoodStartIsInTheFileToo() throws IOException {
        Path log = folder.resolve("tasks.log");
        Path tasks = Files.write(folder.resolve("tasks.txt"), List.of("Buy milk", "Call Ada"));
        LoggedTasks.logTo(log.toString());
        try (ProgramRun run = ProgramRun.start(new LoggedTasks(tasks), 60, 3)) {
            run.await("2 tasks");
        }
        String written = Files.readString(log);
        assertTrue(written.contains("loaded 2 tasks"), written);
    }

    @Test
    void printedTextGoesToTheFile() throws IOException {
        PrintStream out = System.out;
        Path log = folder.resolve("printed.log");
        var terminal = new MemoryTerminal(40, 3);
        try (terminal; EventLoop loop = EventLoop.builder(terminal).build()) {
            LoggedTasks.runQuietly(loop, new Printing(), log);
        }
        assertEquals(List.of("printed by a library"), Files.readAllLines(log));
        assertFalse(terminal.written().contains("printed"));
        assertSame(out, System.out);
    }

    @Test
    void controlCharactersAreReplaced() {
        assertEquals("Buy?[31m milk??Call Ada", LoggedTasks.oneLine("Buy\u001b[31m milk\r\nCall Ada"));
        assertEquals("a?b", LoggedTasks.oneLine("a\u009bb"));
    }

    private static final class Printing implements Program {

        @Override
        public Cmd update(Msg msg) {
            System.out.println("printed by a library");
            return Cmd.quit();
        }

        @Override
        public void render(ScreenBuffer screen) {
            screen.putString(0, 0, "Tasks", Style.DEFAULT);
        }
    }
}
