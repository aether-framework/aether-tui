package de.splatgames.aether.tui.examples.docs.commands;

// @start region="define-a-command-add"
import de.splatgames.aether.tui.command.Command;
import de.splatgames.aether.tui.command.CommandSpec;
import de.splatgames.aether.tui.command.PositionalSpec;
import de.splatgames.aether.tui.core.Cmd;

final class AddCommand {

    private static final PositionalSpec.Rest<String> TITLE =
            PositionalSpec.rest("title")
                    .withDescription("the words of the task")
                    .withRequired(true);

    private AddCommand() {
    }

    static CommandSpec create(TaskStore tasks) {
        return Command.named("add")
                .alias("new")
                .description("Add a task")
                .positional(TITLE)
                .handler(context -> {
                    var words = context.args().values(TITLE);
                    tasks.add(String.join(" ", words));
                    return Cmd.none();
                })
                .build();
    }
}
// @end
