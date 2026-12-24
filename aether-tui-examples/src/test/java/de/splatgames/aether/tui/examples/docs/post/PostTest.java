package de.splatgames.aether.tui.examples.docs.post;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class PostTest {

    @Test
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
                Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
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
