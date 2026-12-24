package de.splatgames.aether.tui.examples.docs.background;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class LoadTasksTest {

    private static final Msg R = new Msg.Input(new KeyEvent.CharKey('r', Modifiers.NONE));

    @Test
    void showsTheTasksWhenTheyArrive() throws IOException {
        CountDownLatch answer = new CountDownLatch(1);
        LoadTasks program = new LoadTasks(() -> {
            answer.await();
            return List.of("Buy milk", "Call Ada");
        });
        try (ProgramRun run = ProgramRun.start(program, 60, 5)) {
            assertEquals(Screens.expected("background/loading.txt"), run.await("Loading"));
            answer.countDown();
            assertEquals(Screens.expected("background/loaded.txt"), run.await("2 tasks"));
        }
    }

    @Test
    void showsWhyTheFileCannotBeRead() throws IOException {
        Path file = Path.of("no-such-folder", "tasks.txt");
        LoadTasks program = new LoadTasks(() -> Files.readAllLines(file));
        try (ProgramRun run = ProgramRun.start(program, 80, 5)) {
            assertEquals(Screens.expected("background/failed.txt"),
                    run.await("Cannot load").replace('\\', '/'));
        }
    }

    @Test
    void quittingInterruptsTheWork() throws InterruptedException {
        CountDownLatch interrupted = new CountDownLatch(1);
        LoadTasks program = new LoadTasks(() -> {
            try {
                new CountDownLatch(1).await();
                return List.of();
            } catch (InterruptedException e) {
                interrupted.countDown();
                throw e;
            }
        });
        try (ProgramRun run = ProgramRun.start(program, 60, 5)) {
            run.await("Loading");
            run.type("q");
            run.awaitEnd();
            assertTrue(interrupted.await(1, TimeUnit.MINUTES));
        }
    }

    @Test
    void calculatesOnAPlatformThread() {
        LongestTitle program = new LongestTitle(List.of("Buy milk", "Water the plants"));
        try (ProgramRun run = ProgramRun.start(program, 60, 2)) {
            run.await("Longest: Water the plants");
            run.type("q");
            run.awaitEnd();
        }
    }

    @Test
    void anOldAnswerIsIgnored() {
        ReloadTasks program = new ReloadTasks(List::of);
        Cmd first = program.update(R);
        Cmd second = program.update(R);
        assertFalse(first.equals(second));
        program.update(new ReloadTasks.Loaded(2, List.of("New")));
        program.update(new ReloadTasks.Loaded(1, List.of("Old")));
        assertEquals("Answer 2\n[ ] New\n", Screens.draw(20, 3, program::render));
    }
}
