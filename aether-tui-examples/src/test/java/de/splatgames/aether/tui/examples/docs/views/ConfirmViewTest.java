package de.splatgames.aether.tui.examples.docs.views;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ConfirmViewTest {

    private static final String DELETE = "\u001b[3~";
    private static final String DOWN = "\u001b[B";
    private static final String ESCAPE = "\u001b";
    private static final String CTRL_C = "\u0003";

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
    void aLoadBehindTheDialogDoesNotDeleteAnotherTask() {
        try (ProgramRun run = start(36, 7)) {
            run.type(DELETE);
            run.await("y: yes");
            run.loop().post(new TasksView.Loaded(List.of("Pay rent", "Buy milk", "Call Ada")));
            run.await("Pay rent");
            run.type("y");
            String shown = awaitClosed(run);
            assertEquals("Pay rent\nCall Ada\n", shown.substring(0, 18));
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
