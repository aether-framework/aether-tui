package de.splatgames.aether.tui.examples.docs.tutorial.part1;

import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.ViewStack;

import java.io.IOException;
import java.util.List;

// @start region="tutorial-1-main"
public final class Tasks {

    private Tasks() {
    }

    public static void main(String[] args) throws IOException {
        TaskList tasks = new TaskList(List.of(
                new Task("Buy milk", false),
                new Task("Call Ada", false),
                new Task("Water the plants", false)));
        ViewStack stack = new ViewStack();
        stack.push(new TaskView(tasks));
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(stack);
        }
    }
}
// @end
