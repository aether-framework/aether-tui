package de.splatgames.aether.tui.examples.docs.views;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.examples.docs.views.TasksView.Task;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ConfirmViewTest {

    private static final String DELETE = "\u001b[3~";
    private static final String DOWN = "\u001b[B";
    private static final String ESCAPE = "\u001b";
    private static final String CTRL_C = "\u0003";

    private record Saved(String result) implements Msg {
    }

    private static ProgramRun start(int columns, int rows) {
        ViewStack stack = new ViewStack();
        stack.push(new TasksView());
        return ProgramRun.start(stack, columns, rows);
    }

    private static String awaitClosed(ProgramRun run) {
        return run.await(shown -> !shown.contains("y: yes"), "no dialog");
    }

    @Test
    void theListStaysVisibleBehindTheQuestion() throws IOException {
        try (ProgramRun run = start(36, 7)) {
            assertEquals(Screens.expected("views/dialog-before.txt"), run.await("Buy milk"));
            run.type(DELETE);
            assertEquals(Screens.expected("views/dialog-open.txt"), run.await("y: yes"));
            run.type("y");
            assertEquals(Screens.expected("views/dialog-after.txt"), awaitClosed(run));
        }
    }

    @Test
    void everyOtherKeyKeepsTheTask() {
        try (ProgramRun run = start(36, 7)) {
            for (String answer : List.of("n", ESCAPE)) {
                run.type(DELETE);
                run.await("y: yes");
                run.type(DOWN + "x\r" + answer);
                assertTrue(awaitClosed(run).contains("Buy milk"));
            }
        }
    }

    @Test
    void theRightTaskIsDeletedAfterALoadBehindTheDialog() {
        try (ProgramRun run = start(36, 7)) {
            run.type(DELETE);
            run.await("y: yes");
            run.loop().post(new TasksView.Loaded(List.of(
                    new Task(4, "Buy milk"), new Task(1, "Buy oat milk"), new Task(2, "Call Ada"))));
            run.await("oat");
            run.type("y");
            String shown = awaitClosed(run);
            assertTrue(shown.startsWith("Buy milk\nCall Ada\n\n"), shown);
        }
    }

    @Test
    void nothingIsDeletedIfTheTaskIsGone() {
        try (ProgramRun run = start(36, 7)) {
            run.type(DELETE);
            run.await("y: yes");
            run.loop().post(new TasksView.Loaded(List.of(new Task(2, "Call Ada"))));
            run.await(shown -> !shown.contains("Water"), "the new tasks");
            run.type("y");
            assertTrue(awaitClosed(run).startsWith("Call Ada\n"));
        }
    }

    @Test
    void anEffectOfTheAnswerRuns() throws InterruptedException {
        CountDownLatch saved = new CountDownLatch(1);
        ViewStack stack = new ViewStack();
        stack.push(new TasksView());
        stack.push(new ConfirmView("Save?", () -> Cmd.run(() -> {
            saved.countDown();
            return "saved";
        }, Saved::new, e -> new Saved(String.valueOf(e.getMessage())))));
        try (ProgramRun run = ProgramRun.start(stack, 36, 7)) {
            run.await("Save?");
            run.type("y");
            awaitClosed(run);
            assertTrue(saved.await(10, TimeUnit.SECONDS));
        }
    }

    @Test
    void aSmallWindowCutsTheQuestionOff() throws IOException {
        try (ProgramRun run = start(18, 4)) {
            run.type(DELETE);
            assertEquals(Screens.expected("views/dialog-narrow.txt"), run.await("y: yes"));
        }
        try (ProgramRun run = start(36, 1)) {
            run.type(DELETE);
            run.await("Delete \"Buy milk\"?");
            run.type("y" + CTRL_C);
            run.awaitEnd();
        }
    }

    @Test
    void controlCQuitsFromTheDialog() {
        try (ProgramRun run = start(36, 7)) {
            run.type(DELETE + CTRL_C);
            run.awaitEnd();
        }
    }
}
