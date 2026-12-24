package de.splatgames.aether.tui.examples.docs.commands;

import de.splatgames.aether.tui.command.Command;
import de.splatgames.aether.tui.command.CommandException;
import de.splatgames.aether.tui.command.CommandSpec;
import de.splatgames.aether.tui.command.ParsedArgs;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.examples.docs.untrusted.PlainText;

import java.io.PrintStream;
import java.util.List;

import static de.splatgames.aether.tui.examples.docs.commands.PlanCommand.MINUTES;
import static de.splatgames.aether.tui.examples.docs.commands.PlanCommand.TITLE;

/** A tool with one job: its arguments do not start with the name of a command. */
final class PlanTool {

    private PlanTool() {
    }

    // @start region="read-options-and-arguments-one-command"
    private static final CommandSpec PLAN = Command.named("plan")
            .option(MINUTES)
            .positional(TITLE)
            .handler(context -> Cmd.none())
            .build();

    public static void main(String[] args) {
        System.exit(run(List.of(args), System.out, System.err));
    }

    static int run(List<String> args, PrintStream out, PrintStream err) {
        try {
            ParsedArgs parsed = PLAN.parse(args);
            String title = String.join(" ", parsed.values(TITLE));
            int minutes = parsed.value(MINUTES).orElseThrow();
            out.println(PlainText.clean(title, 200) + ", " + minutes + " minutes");
            return 0;
        } catch (CommandException e) {
            err.println("error: " + PlainText.clean(e.getMessage(), 200));
            return 2;
        }
    }
    // @end
}
