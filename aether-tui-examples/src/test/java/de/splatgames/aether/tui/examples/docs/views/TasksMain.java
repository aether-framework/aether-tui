package de.splatgames.aether.tui.examples.docs.views;

import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.ViewStack;

import java.io.IOException;

/** Runs a view as the program. */
public final class TasksMain {

    private TasksMain() {
    }

    // @start region="views-and-the-stack-main"
    public static void main(String[] args) throws IOException {
        ViewStack stack = new ViewStack();
        stack.push(new TasksView());
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(stack);
        }
    }
    // @end
}
