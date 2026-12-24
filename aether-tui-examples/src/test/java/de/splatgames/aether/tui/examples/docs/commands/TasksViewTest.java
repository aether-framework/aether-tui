package de.splatgames.aether.tui.examples.docs.commands;

import de.splatgames.aether.tui.command.Candidate;
import de.splatgames.aether.tui.command.Command;
import de.splatgames.aether.tui.command.CommandRegistry;
import de.splatgames.aether.tui.command.CommandSpec;
import de.splatgames.aether.tui.command.CompletionRequest;
import de.splatgames.aether.tui.command.HelpRenderer;
import de.splatgames.aether.tui.command.OptionSpec;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TasksViewTest {

    private final TaskStore tasks = new TaskStore();

    @Test
    void typedCommandsAnswerOnTheScreen() throws IOException {
        try (ProgramRun run = start(new TasksView(tasks), 44, 7)) {
            run.await("A new task");
            run.type("Buy milk\r/add Call Ada\r/done 1\r/list\r");
            run.await("2 [ ] Call Ada");
            run.type("/done 7\r");
            assertEquals(Screens.expected("commands/typed.txt"), run.await("no task 7"));
            run.type("\u0015/quit\r");
            run.awaitEnd();
        }
        assertEquals("[[x] Buy milk, [ ] Call Ada]", tasks.all().toString());
    }

    @Test
    void importWorksInTheBackground(@TempDir Path folder) throws IOException {
        Path file = Files.writeString(folder.resolve("more.txt"), "Pay the rent\nCall Ada\n");
        try (ProgramRun run = start(new TasksView(tasks), 200, 5)) {
            run.type("/import '" + file + "'\r");
            run.await("2 tasks added");
            run.type("/import '" + folder.resolve("missing.txt") + "'\r");
            run.await("error: cannot read ");
            run.type("\u0003");
            run.awaitEnd();
        }
        assertEquals(2, tasks.all().size());
    }

    @Test
    void anUnknownCommandStaysInTheField() {
        try (ProgramRun run = start(new TasksView(tasks), 44, 5)) {
            run.type("/frob\r");
            assertEquals("error: unknown command 'frob'\n\n\n\n/frob\n", run.await("error:"));
            run.type("\u0015/add '/etc is full'\r");
            run.await("added: /etc is full");
            run.type("/add \"Buy\r");
            run.await("error: unterminated quote");
        }
    }

    @Test
    void tabCompletes() throws IOException {
        tasks.add("Buy milk");
        tasks.add("Call Ada");
        tasks.add("Water the plants");
        tasks.markAsDone(2);
        try (ProgramRun run = start(new CompletingView(tasks), 44, 3)) {
            run.type("/d\t");
            run.await(shown -> shown.endsWith("/done\n"), "/done");
            run.type("\t");
            assertEquals(Screens.expected("commands/candidates.txt"), run.await("1 Buy milk"));
            run.type("3\t\r");
            run.await("done: Water the plants");
            run.type("/\t");
            run.await("add  done  list  ls  import  quit");
            run.type("\u0003");
            run.awaitEnd();
        }
        assertTrue(tasks.all().getLast().done());
    }

    @Test
    void whatIsOffered() {
        tasks.add("Buy milk");
        CommandRegistry registry = new TaskCommands(tasks, line -> { }).registry();
        registry.register(TagCommand.create(new TreeSet<>()));
        registry.register(PlanTest.withDays());
        assertEquals(List.of("list", "ls"), offered(registry, "l"));
        assertEquals(List.of("add", "remove"), offered(registry, "tag "));
        assertEquals(List.of("--open"), offered(registry, "list -"));
        assertEquals(List.of(), offered(registry, "list "));
        assertEquals(List.of("1"), offered(registry, "done "));
        assertEquals(List.of(), offered(registry, "done 1 "));
        assertEquals(List.of("Monday", "Tuesday"), offered(registry, "on --day "));
        assertEquals(List.of(), offered(registry, "on --day="));
        assertEquals(List.of(), offered(registry, "add "));
        assertEquals(List.of(), offered(registry, "frob "));
        CompletionRequest middle = new CompletionRequest("do|ne 1".replace("|", ""), 2);
        assertEquals("done ne 1", middle.apply(Candidate.of("done")).line());
        CompletionRequest spaces = new CompletionRequest("add ", 4);
        assertEquals("add \"Buy milk\" ", spaces.apply(Candidate.of("Buy milk")).line());
    }

    @Test
    void helpOpensOverTheList() throws IOException {
        CommandRegistry registry = TasksCliTest.withHelp();
        var help = HelpRenderer.standard().renderCommand(List.of(registry.resolve("done").orElseThrow()));
        try (ProgramRun run = start(new HelpView(help), 48, 8)) {
            assertEquals(Screens.expected("commands/help-screen.txt"), run.await("Esc: back"));
            run.type("\u0003");
            run.awaitEnd();
        }
    }

    @Test
    void helpTypedIntoTheProgramIsPushed() throws Exception {
        CommandRegistry registry = TasksCliTest.withHelp();
        ViewStack stack = new ViewStack();
        assertEquals(Cmd.none(), registry.execute("help done", stack));
        assertFalse(stack.isEmpty());
        assertTrue(stack.top().orElseThrow() instanceof HelpView);
    }

    private static List<String> offered(CommandRegistry registry, String line) {
        return registry.complete(new CompletionRequest(line, line.length())).stream()
                .map(Candidate::value).toList();
    }

    private static ProgramRun start(View view, int columns, int rows) {
        ViewStack stack = new ViewStack();
        stack.push(view);
        return ProgramRun.start(stack, columns, rows);
    }

    /** A command whose option value is completed. */
    private static final class PlanTest {

        static CommandSpec withDays() {
            return Command.named("on").option(OptionSpec.value("--day").withCompleter(
                    request -> List.of(Candidate.of("Monday"), Candidate.of("Tuesday"))))
                    .handler(context -> Cmd.none()).build();
        }
    }
}
