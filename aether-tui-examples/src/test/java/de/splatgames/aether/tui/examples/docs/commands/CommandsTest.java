package de.splatgames.aether.tui.examples.docs.commands;

import de.splatgames.aether.tui.command.Command;
import de.splatgames.aether.tui.command.CommandContext;
import de.splatgames.aether.tui.command.CommandException;
import de.splatgames.aether.tui.command.CommandRegistry;
import de.splatgames.aether.tui.command.HelpRenderer;
import de.splatgames.aether.tui.command.OptionSpec;
import de.splatgames.aether.tui.command.PositionalSpec;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CommandsTest {

    // @start region="define-a-command-test"
    @Test
    void addTakesAllWordsAsOneTitle() throws CommandException {
        TaskStore tasks = new TaskStore();
        CommandRegistry registry = new CommandRegistry();
        registry.register(AddCommand.create(tasks));

        Cmd effect = registry.execute(
                List.of("add", "Buy", "milk"), System.out, System.err);

        assertEquals(Cmd.none(), effect);
        assertEquals("[ ] Buy milk", tasks.all().getFirst().toString());
    }
    // @end

    @Test
    void theAliasIsTheSameCommand() throws CommandException {
        TaskStore tasks = new TaskStore();
        CommandRegistry registry = new CommandRegistry();
        registry.register(AddCommand.create(tasks));
        run(registry, "new", "Call Ada");
        assertEquals("[ ] Call Ada", tasks.all().getFirst().toString());
        assertEquals("missing required argument <title> for 'add'", message(registry, "new"));
    }

    @Test
    void aGroupRunsItsSubcommands() throws CommandException {
        var tags = new TreeSet<>(List.of("garden"));
        CommandRegistry registry = new CommandRegistry();
        registry.register(TagCommand.create(tags));
        run(registry, "tag", "add", "home");
        run(registry, "tag", "remove", "garden");
        assertEquals("[home]", tags.toString());
        assertEquals("missing subcommand for 'tag'", message(registry, "tag"));
        assertEquals("unknown subcommand 'home' for 'tag'", message(registry, "tag", "home"));
        assertEquals("missing required argument <name> for 'tag add'", message(registry, "tag", "add"));
    }

    @Test
    void aSubcommandReadsTheOptionOfItsGroup() throws CommandException {
        OptionSpec.Value<String> file = OptionSpec.value("--file").withRequired(true);
        List<String> read = new ArrayList<>();
        CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("tag").option(file).subcommand(Command.named("add").handler(context -> {
            read.add(context.args().value(file).orElseThrow());
            return Cmd.none();
        }).build()).build());
        run(registry, "tag", "--file", "a.txt", "add");
        assertEquals(List.of("a.txt"), read);
        assertEquals("missing required option '--file' for 'tag'", message(registry, "tag", "add"));
        assertEquals("unknown option '--file' for 'tag add'",
                message(registry, "tag", "--file", "a.txt", "add", "--file", "b.txt"));
        assertEquals("unexpected argument 'add' for 'tag'", message(registry, "tag", "--", "add"));
        assertEquals("unexpected argument 'extra' for 'quit'",
                message(new TaskCommands(new TaskStore(), line -> { }).registry(), "quit", "extra"));
    }

    @Test
    void aSourceComesAndGoesTogether() throws CommandException {
        List<String> calls = new ArrayList<>();
        CommandRegistry registry = new CommandRegistry();
        EditCommands edit = new EditCommands(registry, () -> calls.add("save"), () -> calls.add("close"));
        assertEquals("unknown command 'save'", message(registry, "save"));
        edit.fileOpened();
        run(registry, "save");
        assertEquals("source already registered",
                assertThrows(IllegalArgumentException.class, edit::fileOpened).getMessage());
        edit.fileClosed();
        assertEquals("unknown command 'save'", message(registry, "save"));
        assertEquals(List.of("save"), calls);
    }

    @Test
    void aWrongDeclarationThrowsAtTheStart() {
        CommandRegistry registry = new CommandRegistry();
        registry.register(AddCommand.create(new TaskStore()));
        refused("command name already registered: 'add'", () -> registry.register(simple("add").build()));
        refused("command name already registered: 'new'", () -> registry.register(simple("new").build()));
        assertEquals(1, registry.commands().size());
        refused("invalid command name: 'add task'", () -> simple("add task").build());
        refused("command 'tag' has neither a handler nor subcommands", () -> Command.named("tag").build());
        refused("command 'tag' cannot have both arguments and subcommands", () -> simple("tag")
                .positional(PositionalSpec.single("name")).subcommand(simple("add").build()).build());
        refused("argument <title> must be the last in 'add'", () -> simple("add")
                .positional(PositionalSpec.rest("title")).positional(PositionalSpec.single("day")).build());
        refused("required argument <day> follows optional argument <title> in 'add'", () -> simple("add")
                .positional(PositionalSpec.single("title").withRequired(false))
                .positional(PositionalSpec.single("day")).build());
        refused("duplicate option name: '-v' in 'add'", () -> simple("add")
                .option(OptionSpec.flag("-v")).option(OptionSpec.flag("-v")).build());
        refused("invalid option name: 'open'", () -> OptionSpec.flag("open"));
        refused("invalid option name: '-open'", () -> OptionSpec.flag("-open"));
        refused("a required option cannot have a default value: '--day'",
                () -> OptionSpec.value("--day").withDefault("Monday").withRequired(true));
    }

    @Test
    void optionsAndArgumentsAreRead() throws CommandException {
        assertEquals("Buy milk, 15 minutes, any day, last, tags []", plan("Buy", "milk"));
        assertEquals("Buy milk, 5 minutes, 2026-12-31, first, tags [home, shop]",
                plan("--first", "-m", "5", "--due=2026-12-31", "--tag", "home", "--tag", "shop", "Buy", "milk"));
        assertEquals("Buy milk, 5 minutes, any day, last, tags []", plan("Buy", "milk", "--minutes", "5"));
        assertEquals("milk, 15 minutes, any day, last, tags [--first]", plan("--tag", "--first", "milk"));
        assertEquals("milk, -5 minutes, any day, last, tags []", plan("-m", "-5", "milk"));
        assertEquals("-5 degrees, 15 minutes, any day, last, tags []", plan("--", "-5", "degrees"));
    }

    @Test
    void aToolWithoutCommandNamesParsesItsArguments() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        PrintStream toOut = new PrintStream(out, true, UTF_8);
        PrintStream toErr = new PrintStream(err, true, UTF_8);
        assertEquals(0, PlanTool.run(List.of("--minutes", "5", "Buy", "milk"), toOut, toErr));
        assertEquals("Buy milk, 5 minutes", out.toString(UTF_8).strip());
        assertEquals(2, PlanTool.run(List.of("--minutes", "5"), toOut, toErr));
        assertEquals("error: missing required argument <title> for 'plan'", err.toString(UTF_8).strip());
        CommandRegistry registry = new CommandRegistry();
        registry.register(PlanCommand.create(line -> { }));
        assertEquals("unknown command '--minutes'", message(registry, "--minutes", "5", "milk"));
    }

    @Test
    void aConverterRefusesAValue() {
        CommandRegistry registry = new CommandRegistry();
        registry.register(PlanCommand.create(line -> { }));
        assertEquals("invalid value 'soon' for option '--minutes': For input string: \"soon\"",
                message(registry, "plan", "--minutes", "soon", "milk"));
        assertEquals("invalid value 'soon' for option '-m': For input string: \"soon\"",
                message(registry, "plan", "-m", "soon", "milk"));
        assertEquals("invalid value 'tomorrow' for option '--due': expected a date such as 2026-12-31",
                message(registry, "plan", "--due", "tomorrow", "milk"));
        assertEquals("option '--first' given more than once",
                message(registry, "plan", "--first", "--first", "milk"));
        assertEquals("option '--due' requires a value", message(registry, "plan", "milk", "--due"));
        assertEquals("unknown option '-5' for 'plan'", message(registry, "plan", "-5", "degrees"));
        assertEquals("option '--first' does not take a value", message(registry, "plan", "--first=yes", "milk"));
    }

    @Test
    void anUndeclaredObjectIsRefusedWhenItIsRead() {
        OptionSpec.Flag forgotten = OptionSpec.flag("--all");
        PositionalSpec.Single<String> day = PositionalSpec.single("day");
        CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("list").handler(context -> {
            assertFalse(context.args().flag(forgotten));
            return Cmd.none();
        }).build());
        registry.register(Command.named("show").handler(context -> {
            assertTrue(context.args().value(day).isEmpty());
            return Cmd.none();
        }).build());
        refused("option '--all' is not declared by 'list'", () -> run(registry, "list"));
        refused("argument <day> is not declared by 'show'", () -> run(registry, "show"));
    }

    @Test
    void everyFormOfTheSyntaxTable() throws CommandException {
        OptionSpec.Flag a = OptionSpec.flag("-a");
        OptionSpec.Value<String> title = OptionSpec.value("--title").withAliases("-t");
        PositionalSpec.Rest<String> words = PositionalSpec.rest("words");
        List<String> read = new ArrayList<>();
        CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("add").option(a).option(title).positional(words).handler(context -> {
            read.add(context.args().flag(a) + " " + context.args().value(title).orElse("none") + " "
                    + context.args().values(words));
            return Cmd.none();
        }).build());
        for (String line : List.of("--title Milk", "--title=Milk", "--title=", "-t Milk", "--title --a=b", "-",
                "-- -a", "x -a y", "--title=a=b", "\"-a\"", "'--' -a")) {
            var ignored = registry.parse("add " + line).handler()
                    .execute(new CommandContext.ProcessInvocation(registry.parse("add " + line),
                            System.out, System.err));
        }
        assertEquals(List.of("false Milk []", "false Milk []", "false  []", "false Milk []", "false --a=b []",
                "false none [-]", "false none [-a]", "true none [x, y]", "false a=b []", "true none []",
                "false none [-a]"), read);
        assertEquals("unknown option '-tMilk' for 'add'", message(registry, "add", "-tMilk"));
        assertEquals("unknown option '-t=Milk' for 'add'", message(registry, "add", "-t=Milk"));
        assertEquals("unknown option '-aa' for 'add'", message(registry, "add", "-aa"));
        assertEquals("unknown option '--tit' for 'add'", message(registry, "add", "--tit=x"));
        assertEquals("unknown option '--no-a' for 'add'", message(registry, "add", "--no-a"));
        assertEquals("unknown command 'Add'", message(registry, "Add"));
        assertEquals("unknown command '-a'", message(registry, "-a", "add", "x"));
        assertEquals("missing command", message(registry));
    }

    @Test
    void everyFormOfTheQuotingTable() throws CommandException {
        assertEquals(List.of("Buy milk"), words("\"Buy milk\""));
        assertEquals(List.of("Buy milk"), words("'Buy milk'"));
        assertEquals(List.of("Buy milk"), words("Buy\\ milk"));
        assertEquals(List.of("Buy milk"), words("Buy\" \"milk"));
        assertEquals(List.of("say \"hi\""), words("\"say \\\"hi\\\"\""));
        assertEquals(List.of("a\\b"), words("'a\\b'"));
        assertEquals(List.of("a\\b"), words("\"a\\b\""));
        assertEquals(List.of("ab"), words("a\\b"));
        assertEquals(List.of("C:temp"), words("C:\\temp"));
        assertEquals(List.of("C:\\temp"), words("'C:\\temp'"));
        assertEquals(List.of("a", "b"), words("a\tb"));
        assertEquals(List.of("", "x"), words("'' x"));
        assertEquals(List.of("$HOME", "~", "*.txt", "|", "#", ";"), words("$HOME ~ *.txt | # ;"));
        assertEquals("unterminated quote", assertThrows(CommandException.class, () -> words("\"a")).getMessage());
        assertEquals("unterminated quote", assertThrows(CommandException.class, () -> words("don't")).getMessage());
        assertEquals("unfinished escape at end of line",
                assertThrows(CommandException.class, () -> words("a\\")).getMessage());
        assertEquals("unknown command '/add'",
                assertThrows(CommandException.class, () -> new CommandRegistry().parse("/add x")).getMessage());
    }

    @Test
    void helpNamesOptionsAndArguments() throws Exception {
        assertEquals(Screens.expected("commands/help-plan.txt"),
                HelpRenderer.standard().renderCommand(List.of(PlanCommand.create(line -> { }))).plainText());
    }

    private static List<String> words(String line) throws CommandException {
        PositionalSpec.Rest<String> words = PositionalSpec.rest("words");
        CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("echo").positional(words).handler(context -> Cmd.none()).build());
        return registry.parse("echo " + line).values(words);
    }

    private static String plan(String... words) throws CommandException {
        List<String> plans = new ArrayList<>();
        CommandRegistry registry = new CommandRegistry();
        registry.register(PlanCommand.create(plans::add));
        List<String> args = new ArrayList<>(List.of("plan"));
        args.addAll(List.of(words));
        run(registry, args.toArray(String[]::new));
        return plans.getFirst();
    }

    private static Command simple(String name) {
        return Command.named(name).handler(context -> Cmd.none());
    }

    private static void run(CommandRegistry registry, String... args) throws CommandException {
        PrintStream nowhere = new PrintStream(new ByteArrayOutputStream(), true, UTF_8);
        assertEquals(Cmd.none(), registry.execute(List.of(args), nowhere, nowhere));
    }

    private static String message(CommandRegistry registry, String... args) {
        return assertThrows(CommandException.class, () -> run(registry, args)).getMessage();
    }

    private static void refused(String message, Executable declaration) {
        assertEquals(message, assertThrows(IllegalArgumentException.class, declaration).getMessage());
    }
}
