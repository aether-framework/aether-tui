package de.splatgames.aether.tui.examples.docs.commands;

import de.splatgames.aether.tui.command.Command;
import de.splatgames.aether.tui.command.CommandSpec;
import de.splatgames.aether.tui.command.PositionalSpec;
import de.splatgames.aether.tui.core.Cmd;

import java.util.Set;

final class TagCommand {

    private TagCommand() {
    }

    // @start region="define-a-command-group"
    private static final PositionalSpec.Single<String> NAME =
            PositionalSpec.single("name");

    static CommandSpec create(Set<String> tags) {
        CommandSpec add = Command.named("add")
                .description("Add a tag")
                .positional(NAME)
                .handler(context -> {
                    tags.add(context.args().value(NAME).orElseThrow());
                    return Cmd.none();
                })
                .build();
        CommandSpec remove = Command.named("remove")
                .description("Remove a tag")
                .positional(NAME)
                .handler(context -> {
                    tags.remove(context.args().value(NAME).orElseThrow());
                    return Cmd.none();
                })
                .build();
        return Command.named("tag")
                .description("Change the tags")
                .subcommand(add)
                .subcommand(remove)
                .build();
    }
    // @end
}
