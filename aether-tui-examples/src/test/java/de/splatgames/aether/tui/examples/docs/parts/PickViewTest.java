package de.splatgames.aether.tui.examples.docs.parts;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.examples.docs.parts.PickView.Loaded;
import de.splatgames.aether.tui.examples.docs.parts.PickView.Task;
import de.splatgames.aether.tui.view.ViewStack;
import de.splatgames.aether.tui.widgets.ListWidget;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PickViewTest {

    private static final String DOWN = "\u001b[B";
    private static final String END = "\u001b[F";
    private static final String CTRL_C = "\u0003";
    private static final Task MILK = new Task(1, "Buy milk", false);
    private static final Task ADA = new Task(2, "Call Ada", true);

    private static ProgramRun start(List<Task> tasks) {
        ViewStack stack = new ViewStack();
        stack.push(new PickView(tasks));
        return ProgramRun.start(stack, 30, 4);
    }

    @Test
    void enterPicksTheSelectedTask() throws IOException {
        try (ProgramRun run = start(List.of(MILK, ADA))) {
            assertEquals(Screens.expected("parts/list-start.txt"), run.await("Enter: pick"));
            run.type(DOWN + "\r");
            assertEquals(Screens.expected("parts/list-picked.txt"), run.await("Picked"));
        }
    }

    @Test
    void theSelectionStaysOnTheTaskAfterALoad() {
        try (ProgramRun run = start(List.of(MILK, ADA))) {
            run.type(DOWN + "\r");
            run.await("Picked: Call Ada");
            run.loop().post(new Loaded(List.of(new Task(3, "Pay rent", false), MILK, ADA)));
            run.await("Pay rent");
            run.type("\r");
            assertTrue(run.await("Picked: Call Ada").contains("Pay rent"));
        }
    }

    @Test
    void anEmptyListIgnoresEnter() {
        try (ProgramRun run = start(List.of())) {
            run.await("No tasks yet");
            run.type("\r" + DOWN + CTRL_C);
            run.awaitEnd();
        }
    }

    @Test
    void theListScrollsToTheSelection() {
        List<Task> many = IntStream.rangeClosed(1, 9)
                .mapToObj(number -> new Task(number, "Task " + number, false)).toList();
        try (ProgramRun run = start(many)) {
            run.await("Task 1");
            run.type(END);
            String shown = run.await("Task 9");
            assertTrue(shown.startsWith("[ ] Task 7"), shown);
        }
    }

    @Test
    void aClickSelects() {
        try (ProgramRun run = start(List.of(MILK, ADA))) {
            run.await("Buy milk");
            run.type("\u001b[<0;3;2M\r");
            run.await("Picked: Call Ada");
        }
    }

    @Test
    void theListKeepsTheIndexAndCallsNoListener() {
        ListWidget<String> list = new ListWidget<>(task -> task);
        list.onSelectionChange(task -> Cmd.quit());
        list.setItems(List.of("a", "b"));
        list.select(1);
        list.setItems(List.of("new", "a", "b"));
        assertEquals("a", list.selectedItem().orElseThrow());
        list.setItems(List.of("new"));
        assertEquals("new", list.selectedItem().orElseThrow());
        list.setItems(List.of());
        assertTrue(list.selectedItem().isEmpty());
        assertEquals("index out of range [0, 0): 0",
                assertThrows(IllegalArgumentException.class, () -> list.select(0)).getMessage());
    }
}
