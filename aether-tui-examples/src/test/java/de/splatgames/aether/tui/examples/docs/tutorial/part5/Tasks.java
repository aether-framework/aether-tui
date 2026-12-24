package de.splatgames.aether.tui.examples.docs.tutorial.part5;

// @start region="tutorial-5-main"
import de.splatgames.aether.tui.command.CommandException;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.ViewStack;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;

public final class Tasks {

    private Tasks() {
    }

    public static void main(String[] args) throws IOException {
        TaskFile file = new TaskFile(Path.of("tasks.txt"));
        if (args.length > 0) {
            System.exit(runCommand(file, List.of(args), System.out, System.err));
        }
        runScreen(file);
    }

    static int runCommand(TaskFile file, List<String> args,
            PrintStream out, PrintStream err) throws IOException {
        TaskList tasks = new TaskList();
        tasks.load(file.read());
        List<Task> before = tasks.all();
        try {
            // These handlers finish their work and return no effect.
            Cmd ignored = TaskCommands.create(tasks, out::println)
                    .execute(args, out, err);
        } catch (CommandException e) {
            err.println("Error: " + e.getMessage());
            return 2;
        }
        if (!tasks.all().equals(before)) {
            file.write(tasks.all());
        }
        return 0;
    }

    private static void runScreen(TaskFile file) throws IOException {
        TaskList tasks = new TaskList();
        ViewStack stack = new ViewStack();
        stack.push(new TaskView(tasks, file::read));
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(stack);
        }
        if (tasks.isLoaded()) {
            file.write(tasks.all());
        }
    }
}
// @end
