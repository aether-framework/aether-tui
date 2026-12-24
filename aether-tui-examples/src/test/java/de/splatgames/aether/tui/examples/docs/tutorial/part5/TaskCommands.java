package de.splatgames.aether.tui.examples.docs.tutorial.part5;

// @start region="tutorial-5-commands"
import de.splatgames.aether.tui.command.Command;
import de.splatgames.aether.tui.command.CommandContext;
import de.splatgames.aether.tui.command.CommandException;
import de.splatgames.aether.tui.command.CommandRegistry;
import de.splatgames.aether.tui.command.PositionalSpec;
import de.splatgames.aether.tui.core.Cmd;

import java.util.List;
import java.util.function.Consumer;

public final class TaskCommands {

    private static final PositionalSpec.Rest<String> TITLE =
            PositionalSpec.rest("title")
                    .withDescription("the words of the task")
                    .withRequired(true);
    private static final PositionalSpec.Single<Integer> NUMBER =
            PositionalSpec.single("number", Integer::parseInt)
                    .withDescription("the number that list shows");

    private final TaskList tasks;
    private final Consumer<String> answer;

    private TaskCommands(TaskList tasks, Consumer<String> answer) {
        this.tasks = tasks;
        this.answer = answer;
    }

    /** The commands for these tasks. Each answer goes to {@code answer}. */
    public static CommandRegistry create(TaskList tasks, Consumer<String> answer) {
        TaskCommands commands = new TaskCommands(tasks, answer);
        CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("add").description("Add a task")
                .positional(TITLE).handler(commands::add).build());
        registry.register(Command.named("done")
                .description("Mark a task as done")
                .positional(NUMBER).handler(commands::done).build());
        registry.register(Command.named("list").description("List the tasks")
                .handler(commands::list).build());
        return registry;
    }

    private Cmd add(CommandContext context) throws CommandException {
        String title = String.join(" ", context.args().values(TITLE));
        if (title.isBlank()) {
            throw new CommandException(
                    "the title is empty", context.args().path());
        }
        tasks.add(title);
        answer.accept("Added task " + tasks.all().size());
        return Cmd.none();
    }
// @end

    // @start region="tutorial-5-done-list"
    private Cmd done(CommandContext context) throws CommandException {
        int number = context.args().value(NUMBER).orElseThrow();
        if (number < 1 || number > tasks.all().size()) {
            throw new CommandException(
                    "there is no task " + number, context.args().path());
        }
        if (!tasks.all().get(number - 1).done()) {
            tasks.toggle(number - 1);
        }
        answer.accept("Task " + number + " is done");
        return Cmd.none();
    }

    private Cmd list(CommandContext context) {
        List<Task> all = tasks.all();
        if (context instanceof CommandContext.InteractiveInvocation) {
            long open = all.stream().filter(task -> !task.done()).count();
            answer.accept(open + " of " + all.size() + " tasks are open");
            return Cmd.none();
        }
        for (int i = 0; i < all.size(); i++) {
            answer.accept((i + 1) + " " + all.get(i).line());
        }
        return Cmd.none();
    }
    // @end
}
