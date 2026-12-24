package de.splatgames.aether.tui.examples.docs.tutorial.part5;

// @start region="tutorial-5-test"
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class TaskViewTest {

    private final TaskList tasks = new TaskList();
    private final ViewStack stack = new ViewStack();

    private void press(KeyEvent key) {
        var ignored = stack.update(new Msg.Input(key));
    }

    private void press(SpecialKeyType key) {
        press(new KeyEvent.SpecialKey(key, Modifiers.NONE));
    }

    private void type(String text) {
        text.chars().forEach(letter ->
                press(new KeyEvent.CharKey(letter, Modifiers.NONE)));
    }

    @Test
    void addsTasksAndRunsCommands() {
        stack.push(new TaskView(tasks, List::of));
        // No event loop: the test ignores the effects and sends the result.
        var ignored = stack.init();
        ignored = stack.update(new TaskView.Loaded(List.of()));

        press(SpecialKeyType.TAB);
        type("Buy quinoa");
        press(SpecialKeyType.ENTER);
        assertEquals(List.of(new Task("Buy quinoa", false)), tasks.all());

        type("/done 1");
        press(SpecialKeyType.ENTER);
        assertEquals(List.of(new Task("Buy quinoa", true)), tasks.all());
    }
}
// @end
