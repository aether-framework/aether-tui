package de.splatgames.aether.tui.examples.docs.post;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.examples.docs.harness.MemoryTerminal;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PostTest {

    @Test
    @Timeout(60)
    void aChangedFileReachesTheScreen(@TempDir Path folder) throws Exception {
        Path file = folder.resolve("tasks.txt");
        Files.write(file, List.of("Buy milk"));
        try (ProgramRun run = ProgramRun.start(new WatchTasks(file), 40, 5)) {
            assertEquals(Screens.expected("post/before.txt"), run.await("Tasks: 1"));
            Thread watcher = Thread.ofVirtual().start(() -> WatchTasks.watch(file, run.loop()));
            // The watcher needs a moment to register: replace the file until it has seen it.
            String shown = run.screen();
            while (!shown.contains("Tasks: 2")) {
                Path next = Files.write(folder.resolve("next.txt"), List.of("Buy milk", "Call Ada"));
                try {
                    Files.move(next, file, StandardCopyOption.ATOMIC_MOVE);
                } catch (FileSystemException e) {
                    // Windows does not replace a file while the program reads it: the next round does.
                    assertTrue(OS.WINDOWS.isCurrentOs(), e::toString);
                }
                Thread.sleep(20);
                shown = run.screen();
            }
            assertEquals(Screens.expected("post/after.txt"), shown);
            run.type("q");
            run.awaitEnd();
            watcher.interrupt();
            watcher.join();
        }
    }

    @Test
    void aFailedWatcherStaysVisibleAfterTheLoad(@TempDir Path folder) throws Exception {
        Path file = Files.write(folder.resolve("tasks.txt"), List.of("Buy milk"));
        WatchTasks program = new WatchTasks(file);
        program.init();
        program.update(new WatchTasks.WatchFailed(new IOException("no watch")));
        program.update(new WatchTasks.Loaded(1, List.of("Buy milk")));
        assertEquals("Tasks: 1 (not watched: java.io.IOException: no watch)\n[ ] Buy milk\n",
                Screens.draw(60, 3, program::render));
    }

    @Test
    @Timeout(60)
    void theImportReportsToItsOwnEventLoop(@TempDir Path folder) throws Exception {
        Path first = Files.write(folder.resolve("one.txt"), List.of("Buy milk", "Call Ada"));
        Path second = Files.write(folder.resolve("two.txt"), List.of("Water the plants"));
        List<String> screens = new ArrayList<>();
        try (MemoryTerminal terminal = new MemoryTerminal(40, 1);
                EventLoop loop = EventLoop.builder(terminal).build()) {
            ImportTasks program = new ImportTasks(loop, List.of(first, second));
            terminal.type("i");
            loop.run(new Program() {
                @Override
                public Cmd update(Msg msg) {
                    Cmd next = program.update(msg);
                    screens.add(Screens.draw(40, 1, program::render));
                    return msg instanceof ImportTasks.Imported ? Cmd.quit() : next;
                }

                @Override
                public void render(ScreenBuffer screen) {
                    program.render(screen);
                }
            });
        }
        assertEquals("Imported 3 tasks\n", screens.getLast());
        assertTrue(screens.contains("2 of 2 files\n"));
    }

    @Test
    void onlyTheLatestProgressWaits() {
        ImportProgress progress = new ImportProgress();
        Program program = new Program() {
            private String line = "Waiting";

            @Override
            public Cmd update(Msg msg) {
                if (msg instanceof ImportProgress.Changed) {
                    ImportProgress.Progress shown = progress.take();
                    line = shown.done() + " of " + shown.total();
                }
                return Cmd.none();
            }

            @Override
            public void render(ScreenBuffer screen) {
                screen.putString(0, 0, line, Style.DEFAULT);
            }
        };
        try (ProgramRun run = ProgramRun.start(program, 20, 2)) {
            run.await("Waiting");
            for (int done = 1; done <= 1000; done++) {
                progress.report(run.loop(), done, 1000);
            }
            run.await("1000 of 1000");
        }
    }
}
