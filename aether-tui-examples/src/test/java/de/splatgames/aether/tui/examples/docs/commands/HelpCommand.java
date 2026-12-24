package de.splatgames.aether.tui.examples.docs.commands;

import de.splatgames.aether.tui.command.Command;
import de.splatgames.aether.tui.command.CommandContext;
import de.splatgames.aether.tui.command.CommandException;
import de.splatgames.aether.tui.command.CommandRegistry;
import de.splatgames.aether.tui.command.CommandSpec;
import de.splatgames.aether.tui.command.HelpRenderer;
import de.splatgames.aether.tui.command.HelpText;
import de.splatgames.aether.tui.command.PositionalSpec;
import de.splatgames.aether.tui.core.Cmd;

import java.util.ArrayList;
import java.util.List;

/** The command help, and --help behind any other command. */
final class HelpCommand {

    private HelpCommand() {
    }

    // @start region="show-help-command"
    private static final PositionalSpec.Rest<String> COMMAND =
            PositionalSpec.rest("command")
                    .withDescription("the command to explain");

    static CommandSpec create(CommandRegistry registry) {
        return Command.named("help")
                .description("Show help for all commands or for one")
                .positional(COMMAND)
                .handler(context -> {
                    var words = context.args().values(COMMAND);
                    var renderer = HelpRenderer.standard();
                    HelpText help = words.isEmpty()
                            ? renderer.renderOverview(registry.commands())
                            : renderer.renderCommand(find(registry, words));
                    switch (context) {
                        case CommandContext.ProcessInvocation shell ->
                                shell.out().print(help.plainText());
                        case CommandContext.InteractiveInvocation typed ->
                                typed.stack().push(new HelpView(help));
                    }
                    return Cmd.none();
                })
                .build();
    }
    // @end

    // @start region="show-help-find"
    /** The commands that the words name, such as tag and add for "tag add". */
    private static List<CommandSpec> find(
            CommandRegistry registry, List<String> words) throws CommandException {
        String first = words.getFirst();
        CommandSpec command = registry.resolve(first).orElseThrow(
                () -> new CommandException("unknown command '" + first + "'"));
        List<CommandSpec> path = new ArrayList<>(List.of(command));
        for (String word : words.subList(1, words.size())) {
            CommandSpec parent = path.getLast();
            if (parent.subcommands().isEmpty()) {
                break;
            }
            path.add(parent.subcommand(word).orElseThrow(
                    () -> new CommandException("unknown subcommand '" + word
                            + "' for '" + parent.name() + "'")));
        }
        return path;
    }
    // @end

    // @start region="show-help-option"
    /** Turns "tag add --help" into "help tag add". */
    static List<String> helpFirst(
            CommandRegistry registry, List<String> args) {
        int help = args.indexOf("--help");
        int end = args.indexOf("--");
        if (help < 0 || (end >= 0 && end < help)) {
            return args;
        }
        try {
            // Correct as it is: --help is the value of an option here.
            var ignored = registry.parse(args);
            return args;
        } catch (CommandException _) {
            List<String> words = new ArrayList<>(List.of("help"));
            args.stream().takeWhile(word -> !word.startsWith("-"))
                    .forEach(words::add);
            return words;
        }
    }
    // @end
}
