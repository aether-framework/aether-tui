package de.splatgames.aether.tui.examples.docs.commands;

import de.splatgames.aether.tui.command.Command;
import de.splatgames.aether.tui.command.CommandSpec;
import de.splatgames.aether.tui.command.OptionSpec;
import de.splatgames.aether.tui.command.ParsedArgs;
import de.splatgames.aether.tui.command.PositionalSpec;
import de.splatgames.aether.tui.core.Cmd;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.function.Consumer;

final class PlanCommand {

    private PlanCommand() {
    }

    // @start region="read-options-and-arguments-declare"
    static final OptionSpec.Flag FIRST = OptionSpec.flag("--first")
            .withDescription("put the task at the top");
    static final OptionSpec.Value<Integer> MINUTES =
            OptionSpec.value("--minutes", Integer::parseInt)
                    .withAliases("-m")
                    .withDescription("how long it takes")
                    .withDefault(15);
    static final OptionSpec.Value<LocalDate> DUE =
            OptionSpec.value("--due", PlanCommand::date)
                    .withLabel("date")
                    .withDescription("the last day, such as 2026-12-31");
    static final OptionSpec.Repeatable<String> TAG =
            OptionSpec.repeatable("--tag")
                    .withDescription("a tag of the task");
    static final PositionalSpec.Rest<String> TITLE =
            PositionalSpec.rest("title")
                    .withDescription("the words of the task")
                    .withRequired(true);
    // @end

    // @start region="read-options-and-arguments-read"
    private static String read(ParsedArgs args) {
        String title = String.join(" ", args.values(TITLE));
        int minutes = args.value(MINUTES).orElseThrow();
        String due = args.value(DUE).map(LocalDate::toString).orElse("any day");
        String place = args.flag(FIRST) ? "first" : "last";
        return title + ", " + minutes + " minutes, " + due
                + ", " + place + ", tags " + args.values(TAG);
    }
    // @end

    // @start region="read-options-and-arguments-date"
    private static LocalDate date(String text) {
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(
                    "expected a date such as 2026-12-31", e);
        }
    }
    // @end

    // @start region="read-options-and-arguments-command"
    static CommandSpec create(Consumer<String> plan) {
        return Command.named("plan")
                .description("Plan a task")
                .option(FIRST)
                .option(MINUTES)
                .option(DUE)
                .option(TAG)
                .positional(TITLE)
                .handler(context -> {
                    plan.accept(read(context.args()));
                    return Cmd.none();
                })
                .build();
    }
    // @end
}
