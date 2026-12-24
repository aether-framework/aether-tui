package de.splatgames.aether.tui.examples.docs.tutorial.part4;

// @start region="tutorial-4-main"
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.ViewStack;

import java.io.IOException;
import java.nio.file.Path;

public final class Tasks {

    private Tasks() {
    }

    public static void main(String[] args) throws IOException {
        TaskFile file = new TaskFile(Path.of("tasks.txt"));
        TaskList tasks = new TaskList();
        ViewStack stack = new ViewStack();
        stack.push(new TaskView(tasks, file::read));
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(stack);
        }
        if (tasks.isChanged()) {
            file.write(tasks.all());
        }
    }
}
// @end
