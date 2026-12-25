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
