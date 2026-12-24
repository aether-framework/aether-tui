package de.splatgames.aether.tui.examples.docs.tutorial.part4;

/** The program with a file that takes three seconds, to look at the spinner. */
public final class SlowTasks {

    private SlowTasks() {
    }

    public static TaskView view(TaskList tasks, TaskFile file) {
        // @start region="tutorial-4-slow"
        return new TaskView(tasks, () -> {
            Thread.sleep(3000);
            return file.read();
        });
        // @end
    }
}
