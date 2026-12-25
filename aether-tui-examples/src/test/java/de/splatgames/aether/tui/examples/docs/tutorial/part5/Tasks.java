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
import java.util.ArrayList;
import java.util.List;

public final class Tasks {

    private Tasks() {
    }

    public static void main(String[] args) {
        TaskFile file = new TaskFile(Path.of("tasks.txt"));
        try {
            if (args.length > 0) {
                System.exit(runCommand(
                        file, List.of(args), System.out, System.err));
            }
            runScreen(file);
        } catch (IOException e) {
            report(System.err, e.toString());
            System.exit(1);
        }
    }

    static int runCommand(TaskFile file, List<String> args,
            PrintStream out, PrintStream err) throws IOException {
        TaskList tasks = new TaskList();
        tasks.load(file.read());
        List<String> answers = new ArrayList<>();
        try {
            // These handlers finish their work and return no effect.
            Cmd ignored = TaskCommands.create(tasks, answers::add)
                    .execute(args, out, err);
        } catch (CommandException e) {
            report(err, e.getMessage());
            return 2;
        }
        if (tasks.isChanged()) {
            file.write(tasks.all());
        }
        answers.forEach(out::println);
        return 0;
    }

    /** Prints one line of plain text with at most 200 characters. */
    private static void report(PrintStream err, String message) {
        String line = message.replaceAll("[\\p{C}\\p{Zl}\\p{Zp}]", " ");
        err.println("Error: " + line.substring(0, Math.min(200, line.length())));
    }

    private static void runScreen(TaskFile file) throws IOException {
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
