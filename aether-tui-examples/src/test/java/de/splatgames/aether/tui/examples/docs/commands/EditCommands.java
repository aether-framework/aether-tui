package de.splatgames.aether.tui.examples.docs.commands;

import de.splatgames.aether.tui.command.Command;
import de.splatgames.aether.tui.command.CommandRegistry;
import de.splatgames.aether.tui.command.CommandSource;
import de.splatgames.aether.tui.command.CommandSpec;
import de.splatgames.aether.tui.core.Cmd;

import java.util.List;

/** The commands that exist only while a file is open. */
final class EditCommands {

    // @start region="define-a-command-source"
    private final CommandRegistry registry;
    private final CommandSource source;

    EditCommands(CommandRegistry registry, Runnable save, Runnable close) {
        this.registry = registry;
        this.source = () -> List.of(
                command("save", "Save the file", save),
                command("close", "Close the file", close));
    }

    void fileOpened() {
        registry.registerAll(source);
    }

    void fileClosed() {
        registry.unregisterAll(source);
    }
    // @end

    private static CommandSpec command(String name, String description, Runnable action) {
        return Command.named(name).description(description).handler(context -> {
            action.run();
            return Cmd.none();
        }).build();
    }
}
