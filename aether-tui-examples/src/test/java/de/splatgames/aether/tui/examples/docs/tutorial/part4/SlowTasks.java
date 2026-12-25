package de.splatgames.aether.tui.examples.docs.tutorial.part4;

import de.splatgames.aether.tui.view.ViewStack;

/** The program with a file that takes three seconds, to look at the spinner. */
public final class SlowTasks {

    private SlowTasks() {
    }

    public static ViewStack start(TaskList tasks, TaskFile file) {
        ViewStack stack = new ViewStack();
        // @start region="tutorial-4-slow"
        stack.push(new TaskView(tasks, () -> {
            Thread.sleep(3000);
            return file.read();
        }));
        // @end
        return stack;
    }
}
