package de.splatgames.aether.tui.examples.docs.commands;

import de.splatgames.aether.tui.command.CommandException;
import de.splatgames.aether.tui.command.CommandRegistry;
import de.splatgames.aether.tui.command.HelpRenderer;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.examples.docs.untrusted.PlainText;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;

// @start region="run-commands-from-the-shell-main"
public final class TasksCli {

    public static void main(String[] args) {
        Path file = Path.of("tasks.txt");
        System.exit(run(file, List.of(args), System.out, System.err));
    }

    static int run(Path file, List<String> args,
                   PrintStream out, PrintStream err) {
        try {
            TaskStore tasks = TaskStore.load(file);
            CommandRegistry registry =
                    new TaskCommands(tasks, _ -> { }).registry();
            Cmd ignored = registry.execute(args, out, err);
            tasks.saveIfChanged(file);
            return 0;
        } catch (CommandException e) {
            err.println("error: " + PlainText.clean(e.getMessage(), 200));
            if (!e.path().isEmpty()) {
                var help = HelpRenderer.standard().renderCommand(e.path());
                err.println(help.lines().getFirst().text());
            }
            return 2;
        } catch (IOException e) {
            err.println("error: cannot read or write " + file);
            return 1;
        }
    }
}
// @end
