package de.splatgames.aether.tui.examples.docs.tutorial.part4;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class LoadTest {

    private static final String SAVED = "[x] Buy milk\n[ ] Call Ada\n";

    @TempDir
    private Path folder;
    private final TaskList tasks = new TaskList();
    private final CountDownLatch slowDisk = new CountDownLatch(1);

    private static ViewStack stackOf(TaskView view) {
        ViewStack stack = new ViewStack();
        stack.push(view);
        return stack;
    }

    private ProgramRun start(Callable<List<Task>> loader) {
        return ProgramRun.start(stackOf(new TaskView(tasks, loader)), 46, 7);
    }

    private TaskFile saved() throws IOException {
        Path path = folder.resolve("tasks.txt");
        Files.writeString(path, SAVED);
        return new TaskFile(path);
    }

    private Callable<List<Task>> slow(TaskFile file) {
        return () -> {
            slowDisk.await();
            return file.read();
        };
    }

    @Test
    void drawsTheSpinnerFirst() throws IOException {
        ViewStack stack = stackOf(new TaskView(tasks, List::of));
        assertFalse(stack.init().toString().isEmpty());
        assertEquals(Screens.expected("tutorial/part4/loading.txt"), Screens.draw(46, 7, stack::render));
    }

    @Test
    void theTasksReplaceTheSpinner() throws IOException {
        try (ProgramRun run = start(saved()::read)) {
            assertEquals(Screens.expected("tutorial/part4/loaded.txt"), run.await("Call Ada"));
        }
    }

    @Test
    void aTaskTypedTooEarlyStaysInTheField() throws IOException {
        try (ProgramRun run = start(slow(saved()))) {
            run.type("\tBuy bread\r");
            run.await(shown -> shown.contains("+ Buy bread") && shown.contains("Still loading"), "the notice");
            slowDisk.countDown();
            run.await(shown -> shown.contains("[x] Buy milk") && !shown.contains("Still loading"), "the tasks");
            run.type("\t");
            run.await("Space: done");
            assertFalse(tasks.isChanged());
            run.type("\t\r");
            run.await("[ ] Buy bread");
            run.type("\u0003");
            run.awaitEnd();
            assertEquals(3, tasks.all().size());
            assertTrue(tasks.isChanged());
        }
    }

    @Test
    void leavingWhileItLoadsKeepsTheFile() throws IOException {
        try (ProgramRun run = start(slow(saved()))) {
            run.await("Loading");
            run.type("q");
            run.awaitEnd();
            assertFalse(tasks.isLoaded());
            assertFalse(tasks.isChanged());
        }
    }

    @Test
    void aFileThatCannotBeReadIsReportedAndNeverReplaced() throws IOException {
        Path path = folder.resolve("tasks.txt");
        Files.write(path, new byte[] {(byte) 0xff, (byte) 0xfe});
        try (ProgramRun run = start(new TaskFile(path)::read)) {
            run.await("Cannot read the tasks");
            run.type("\tx\r");
            run.await(shown -> shown.contains("+ x") && shown.contains("Cannot read"), "the notice");
            run.type("\u0003");
            run.awaitEnd();
            assertFalse(tasks.isLoaded());
            assertFalse(tasks.isChanged());
        }
    }

    @Test
    void readsWhatItWrote() throws IOException {
        TaskFile file = new TaskFile(folder.resolve("tasks.txt"));
        assertEquals(List.of(), file.read());
        List<Task> all = List.of(new Task("Buy\nmilk", true), new Task("[x] odd", false));
        file.write(all);
        assertEquals(all, file.read());
        assertEquals("Buy milk", all.getFirst().title());
        Files.writeString(folder.resolve("tasks.txt"), "from an editor\n\n[x] done\n");
        assertEquals(List.of(new Task("from an editor", false), new Task("done", true)), file.read());
    }

    @Test
    void theSlowVariantLoadsToo() throws IOException {
        try (ProgramRun run = ProgramRun.start(SlowTasks.start(tasks, saved()), 46, 7)) {
            run.await("[x] Buy milk");
        }
    }
}
