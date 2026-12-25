package de.splatgames.aether.tui.examples.docs.commands;

// @start region="run-commands-from-the-shell-fields"
import de.splatgames.aether.tui.command.Candidate;
import de.splatgames.aether.tui.command.Command;
import de.splatgames.aether.tui.command.CommandContext;
import de.splatgames.aether.tui.command.CommandException;
import de.splatgames.aether.tui.command.CommandRegistry;
import de.splatgames.aether.tui.command.CompletionRequest;
import de.splatgames.aether.tui.command.OptionSpec;
import de.splatgames.aether.tui.command.PositionalSpec;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.docs.untrusted.PlainText;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;

/** The commands of the task list, for the shell and for the program. */
final class TaskCommands {

    private static final PositionalSpec.Rest<String> TITLE =
            PositionalSpec.rest("title")
                    .withDescription("the words of the task")
                    .withRequired(true);
    private static final OptionSpec.Flag OPEN = OptionSpec.flag("--open")
            .withDescription("only tasks that are not done");
    private static final PositionalSpec.Single<Path> FILE =
            PositionalSpec.<Path>single("file", Path::of)
                    .withDescription("a text file with one task in each line");

    private final TaskStore tasks;
    private final Consumer<String> screen;

    TaskCommands(TaskStore tasks, Consumer<String> screen) {
        this.tasks = tasks;
        this.screen = screen;
    }
    // @end

    // @start region="complete-commands-numbers"
    private final PositionalSpec.Single<Integer> number =
            PositionalSpec.<Integer>single("number", Integer::parseInt)
                    .withDescription("the number that list shows")
                    .withCompleter(this::openNumbers);

    private List<Candidate> openNumbers(CompletionRequest request) {
        var all = tasks.all();
        return IntStream.rangeClosed(1, all.size())
                .filter(n -> !all.get(n - 1).done())
                .filter(n -> String.valueOf(n).startsWith(request.word()))
                .mapToObj(n -> new Candidate(String.valueOf(n),
                        n + " " + all.get(n - 1).title(), "", true))
                .toList();
    }
    // @end

    // @start region="run-commands-from-the-shell-registry"
    CommandRegistry registry() {
        CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("add")
                .description("Add a task")
                .positional(TITLE).handler(this::add).build());
        registry.register(Command.named("done")
                .description("Mark a task as done")
                .positional(number).handler(this::done).build());
        registry.register(Command.named("list").alias("ls")
                .description("List the tasks")
                .option(OPEN).handler(this::list).build());
        registry.register(Command.named("import")
                .description("Add the tasks of a text file")
                .positional(FILE).handler(this::importFile).build());
        registry.register(Command.named("quit")
                .description("Leave the program")
                .handler(context -> Cmd.quit()).build());
        return registry;
    }
    // @end

    // @start region="run-typed-commands-handler"
    private Cmd done(CommandContext context) throws CommandException {
        int n = context.args().value(number).orElseThrow();
        if (n < 1 || n > tasks.all().size()) {
            throw new CommandException("there is no task " + n);
        }
        tasks.markAsDone(n);
        answer(context, "done: " + tasks.all().get(n - 1).title());
        return Cmd.none();
    }

    private void answer(CommandContext context, String text) {
        String line = PlainText.clean(text, 200);
        switch (context) {
            case CommandContext.ProcessInvocation shell ->
                    shell.out().println(line);
            case CommandContext.InteractiveInvocation _ ->
                    screen.accept(line);
        }
    }
    // @end

    // @start region="run-commands-from-the-shell-handlers"
    private Cmd add(CommandContext context) throws CommandException {
        String title = String.join(" ", context.args().values(TITLE));
        if (title.isBlank()) {
            throw new CommandException(
                    "the title is empty", context.args().path());
        }
        tasks.add(title);
        answer(context, "added: " + title);
        return Cmd.none();
    }

    private Cmd list(CommandContext context) {
        boolean onlyOpen = context.args().flag(OPEN);
        int n = 0;
        for (TaskStore.Task task : tasks.all()) {
            n++;
            if (!(onlyOpen && task.done())) {
                answer(context, n + " " + task);
            }
        }
        return Cmd.none();
    }
    // @end

    // @start region="run-typed-commands-import"
    record Imported(List<String> titles) implements Msg {
    }

    record NotImported(String reason) implements Msg {
    }

    private Cmd importFile(CommandContext context) throws CommandException {
        Path file = context.args().value(FILE).orElseThrow();
        if (context instanceof CommandContext.InteractiveInvocation) {
            return Cmd.run(() -> Files.readAllLines(file),
                    Imported::new,
                    failure -> new NotImported("cannot read " + file));
        }
        try {
            List<String> titles = Files.readAllLines(file);
            titles.forEach(tasks::add);
            answer(context, titles.size() + " tasks added");
            return Cmd.none();
        } catch (IOException e) {
            throw new CommandException("cannot read " + file, e);
        }
    }
    // @end
}
