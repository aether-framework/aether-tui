package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.view.ViewStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandRegistryTest {

    @NotNull
    private static final CommandHandler NONE = context -> Cmd.none();

    @NotNull
    private final List<CompletionRequest> keyRequests = new ArrayList<>();
    @NotNull
    private final List<CompletionRequest> valueRequests = new ArrayList<>();
    @NotNull
    private final List<CompletionRequest> scopeRequests = new ArrayList<>();
    @NotNull
    private final List<CompletionRequest> wordRequests = new ArrayList<>();

    @NotNull
    private final PositionalSpec.Single<String> key = PositionalSpec.single("key")
            .withCompleter(recording(this.keyRequests, "user.name"));
    @NotNull
    private final PositionalSpec.Single<String> value = PositionalSpec.single("value").withRequired(false)
            .withCompleter(recording(this.valueRequests, "value-1"));
    @NotNull
    private final OptionSpec.Flag json = OptionSpec.flag("-j").withAliases("--json")
            .withDescription("machine-readable output");
    @NotNull
    private final OptionSpec.Value<String> scope = OptionSpec.value("--scope")
            .withDescription("where to write\nsecond line").withDefault("user")
            .withCompleter(recording(this.scopeRequests, "user", "project"));
    @NotNull
    private final PositionalSpec.Rest<String> words = PositionalSpec.rest("words")
            .withCompleter(recording(this.wordRequests, "hello"));

    @NotNull
    private final CommandSpec config = Command.named("config").alias("cfg")
            .description("Show or edit configuration\nwith more text").positional(this.key).positional(this.value)
            .option(this.json).option(this.scope).handler(NONE).build();
    @NotNull
    private final CommandSpec add = Command.named("add").positional(PositionalSpec.single("name"))
            .handler(NONE).build();
    @NotNull
    private final CommandSpec remove = Command.named("remove").alias("rm")
            .positional(PositionalSpec.single("name")).handler(NONE).build();
    @NotNull
    private final CommandSpec remote = Command.named("remote").description("Manage remotes")
            .option(OptionSpec.value("--timeout")).subcommand(this.add).subcommand(this.remove).build();
    @NotNull
    private final CommandSpec echo = Command.named("echo").positional(this.words).handler(NONE).build();

    @NotNull
    private static CompletionProvider recording(@NotNull final List<CompletionRequest> requests,
                                                @NotNull final String... values) {
        return request -> {
            requests.add(request);
            return Arrays.stream(values).map(Candidate::of).toList();
        };
    }

    @NotNull
    private CommandRegistry filled() {
        CommandRegistry registry = new CommandRegistry();
        registry.register(this.config);
        registry.register(this.remote);
        registry.register(this.echo);
        return registry;
    }

    @NotNull
    private static List<String> values(@NotNull final List<Candidate> candidates) {
        return candidates.stream().map(Candidate::value).toList();
    }

    @NotNull
    private static List<Candidate> complete(@NotNull final CommandRegistry registry, @NotNull final String line) {
        return registry.complete(new CompletionRequest(line, line.length()));
    }

    @NotNull
    private static CommandSpec named(@NotNull final String name, @NotNull final String... aliases) {
        Command builder = Command.named(name).handler(NONE);
        for (String alias : aliases) {
            builder.alias(alias);
        }
        return builder.build();
    }

    @SuppressWarnings("ReferenceEquality")
    private static boolean contains(@NotNull final Cmd command, @NotNull final Cmd target) {
        if (command == target) {
            return true;
        }
        return command instanceof Cmd.Batch(List<Cmd> commands)
                && commands.stream().anyMatch(inner -> contains(inner, target));
    }

    // A view that counts its onEnter calls and returns a caller-chosen command from it.
    private static final class CountingView implements View {

        @NotNull
        final Cmd onEnter;
        int entered;

        CountingView(@NotNull final Cmd onEnter) {
            this.onEnter = onEnter;
        }

        @Override
        @NotNull
        public Cmd onEnter(@NotNull final ViewContext context) {
            this.entered++;
            return this.onEnter;
        }

        @Override
        @NotNull
        public DispatchResult handle(@NotNull final Msg msg) {
            return DispatchResult.ignored();
        }

        @Override
        public void render(@NotNull final ScreenBuffer screen) {
        }
    }

    // A bottom view that executes a command line for every Go message, as a prompt does on Enter.
    private static final class PromptView implements View {

        @NotNull
        final CommandRegistry registry;
        @Nullable
        ViewContext context;
        @Nullable
        Cmd executed;

        PromptView(@NotNull final CommandRegistry registry) {
            this.registry = registry;
        }

        @Override
        @NotNull
        public Cmd onEnter(@NotNull final ViewContext context) {
            this.context = context;
            return Cmd.none();
        }

        @Override
        @NotNull
        public DispatchResult handle(@NotNull final Msg msg) {
            if (msg instanceof Go(String line) && this.context != null) {
                try {
                    this.executed = this.registry.execute(line, this.context.stack());
                } catch (CommandException e) {
                    throw new IllegalStateException(e);
                }
                return DispatchResult.consumed(this.executed);
            }
            return DispatchResult.ignored();
        }

        @Override
        public void render(@NotNull final ScreenBuffer screen) {
        }
    }

    private record Go(@NotNull String line) implements Msg {
    }

    @Test
    void registerAndResolveByNameAndAlias() {
        CommandRegistry registry = filled();
        assertEquals(Optional.of(this.config), registry.resolve("config"));
        assertEquals(Optional.of(this.config), registry.resolve("cfg"));
        assertEquals(Optional.empty(), registry.resolve("Config"));
        assertEquals(Optional.empty(), registry.resolve("add"));
        assertThrows(NullPointerException.class, () -> registry.resolve(null));
        assertThrows(NullPointerException.class, () -> registry.register(null));
    }

    @Test
    void conflictingNameThrowsAndLeavesUnchanged() {
        CommandRegistry registry = filled();
        IllegalArgumentException alias =
                assertThrows(IllegalArgumentException.class, () -> registry.register(named("settings", "config")));
        assertEquals("command name already registered: 'config'", alias.getMessage());
        IllegalArgumentException name =
                assertThrows(IllegalArgumentException.class, () -> registry.register(named("cfg")));
        assertEquals("command name already registered: 'cfg'", name.getMessage());
        assertEquals(List.of(this.config, this.remote, this.echo), registry.commands());
    }

    @Test
    void registerAllIsAtomic() {
        CommandRegistry registry = filled();
        CommandSource conflictingEachOther = () -> List.of(named("a"), named("b", "a"));
        IllegalArgumentException e =
                assertThrows(IllegalArgumentException.class, () -> registry.registerAll(conflictingEachOther));
        assertEquals("command name already registered: 'a'", e.getMessage());
        CommandSource conflictingRegistry = () -> List.of(named("fresh"), named("echo"));
        assertThrows(IllegalArgumentException.class, () -> registry.registerAll(conflictingRegistry));
        assertEquals(List.of(this.config, this.remote, this.echo), registry.commands());
        assertEquals(Optional.empty(), registry.resolve("fresh"));

        CommandSpec x = named("x");
        CommandSpec y = named("y");
        registry.registerAll(() -> List.of(x, y));
        assertEquals(List.of(this.config, this.remote, this.echo, x, y), registry.commands());
    }

    @Test
    void sameSourceTwiceThrows() {
        CommandRegistry registry = new CommandRegistry();
        CommandSource source = () -> List.of(named("a"));
        registry.registerAll(source);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> registry.registerAll(source));
        assertEquals("source already registered", e.getMessage());
        assertEquals(1, registry.commands().size());
    }

    @Test
    void sourceReturningNullThrows() {
        CommandRegistry registry = filled();
        NullPointerException e = assertThrows(NullPointerException.class, () -> registry.registerAll(() -> null));
        assertEquals("source returned null", e.getMessage());
        List<CommandSpec> withNull = new ArrayList<>();
        withNull.add(named("z"));
        withNull.add(null);
        assertThrows(NullPointerException.class, () -> registry.registerAll(() -> withNull));
        assertEquals(List.of(this.config, this.remote, this.echo), registry.commands());
        assertThrows(NullPointerException.class, () -> registry.registerAll(null));
    }

    @Test
    void sourceThrowingLeavesUnchanged() {
        CommandRegistry registry = filled();
        IllegalStateException boom = new IllegalStateException("boom");
        assertSame(boom, assertThrows(IllegalStateException.class, () -> registry.registerAll(() -> {
            throw boom;
        })));
        assertEquals(List.of(this.config, this.remote, this.echo), registry.commands());
    }

    @Test
    void emptySourceCanBeRegisteredAgain() {
        CommandRegistry registry = new CommandRegistry();
        List<List<CommandSpec>> answers = new ArrayList<>(List.of(List.of(), List.of(named("late"))));
        CommandSource source = answers::removeFirst;
        registry.registerAll(source);
        assertEquals(List.of(), registry.commands());
        registry.registerAll(source);
        assertEquals(1, registry.commands().size());
        assertThrows(IllegalArgumentException.class, () -> registry.registerAll(source));
    }

    @Test
    void unregisterByAlias() {
        CommandRegistry registry = filled();
        assertTrue(registry.unregister("cfg"));
        assertEquals(Optional.empty(), registry.resolve("config"));
        assertFalse(registry.unregister("cfg"));
        assertEquals(List.of(this.remote, this.echo), registry.commands());
        assertThrows(NullPointerException.class, () -> registry.unregister(null));
    }

    @Test
    void unregisterAllCountsAndIgnoresUnknown() {
        CommandRegistry registry = filled();
        CommandSpec a = named("a");
        CommandSpec b = named("b");
        CommandSource source = () -> List.of(a, b);
        registry.registerAll(source);
        assertEquals(0, registry.unregisterAll(() -> List.of(a, b)));
        assertEquals(2, registry.unregisterAll(source));
        assertEquals(0, registry.unregisterAll(source));
        assertEquals(List.of(this.config, this.remote, this.echo), registry.commands());
        registry.registerAll(source);
        assertEquals(5, registry.commands().size());
        assertThrows(NullPointerException.class, () -> registry.unregisterAll(null));
    }

    @Test
    void commandsInRegistrationOrderUnmodifiable() {
        CommandRegistry registry = filled();
        List<CommandSpec> snapshot = registry.commands();
        assertEquals(List.of(this.config, this.remote, this.echo), snapshot);
        assertThrows(UnsupportedOperationException.class, () -> snapshot.add(this.add));
        registry.unregister("echo");
        assertEquals(List.of(this.config, this.remote, this.echo), snapshot);
    }

    @Test
    void parseLineMissingCommand() {
        CommandRegistry registry = filled();
        for (String line : List.of("", "   ", "\t")) {
            CommandException e = assertThrows(CommandException.class, () -> registry.parse(line));
            assertEquals("missing command", e.getMessage());
            assertEquals(List.of(), e.path());
        }
        assertEquals("missing command",
                assertThrows(CommandException.class, () -> registry.parse(List.<String>of())).getMessage());
    }

    @Test
    void parseUnknownCommandHasEmptyPath() {
        CommandRegistry registry = filled();
        CommandException e = assertThrows(CommandException.class, () -> registry.parse("nope --json"));
        assertEquals("unknown command 'nope'", e.getMessage());
        assertEquals(List.of(), e.path());
        assertEquals("unknown command ''",
                assertThrows(CommandException.class, () -> registry.parse("'' x")).getMessage());
    }

    @Test
    void parseLineTokenizerErrorsPropagate() {
        CommandRegistry registry = filled();
        CommandException quote = assertThrows(CommandException.class, () -> registry.parse("config \"key"));
        assertEquals("unterminated quote", quote.getMessage());
        assertEquals(List.of(), quote.path());
        assertEquals("unfinished escape at end of line",
                assertThrows(CommandException.class, () -> registry.parse("config key\\")).getMessage());
    }

    @Test
    void parseLineAndArguments() throws CommandException {
        CommandRegistry registry = filled();
        ParsedArgs line = registry.parse("cfg --scope 'my scope' \"the key\"");
        assertEquals(List.of(this.config), line.path());
        assertEquals(Optional.of("my scope"), line.value(this.scope));
        assertEquals(Optional.of("the key"), line.value(this.key));
        ParsedArgs arguments = registry.parse(List.of("remote", "rm", "origin"));
        assertEquals(List.of(this.remote, this.remove), arguments.path());
        CommandException e = assertThrows(CommandException.class, () -> registry.parse("remote add"));
        assertEquals(List.of(this.remote, this.add), e.path());
        assertThrows(NullPointerException.class, () -> registry.parse((String) null));
        assertThrows(NullPointerException.class, () -> registry.parse((List<String>) null));
    }

    @Test
    void executeProcessWritesToGivenStreams() throws CommandException {
        CommandRegistry registry = new CommandRegistry();
        PositionalSpec.Rest<String> text = PositionalSpec.rest("text");
        registry.register(Command.named("say").positional(text).handler(context -> {
            if (context instanceof CommandContext.ProcessInvocation process) {
                process.out().print(String.join(" ", context.args().values(text)));
                process.err().print("done");
            }
            return Cmd.none();
        }).build());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        Cmd result = registry.execute(List.of("say", "hello", "world"),
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        assertEquals(Cmd.none(), result);
        assertEquals("hello world", out.toString(StandardCharsets.UTF_8));
        assertEquals("done", err.toString(StandardCharsets.UTF_8));

        PrintStream stream = new PrintStream(new ByteArrayOutputStream());
        assertThrows(NullPointerException.class, () -> registry.execute(null, stream, stream));
        assertThrows(NullPointerException.class, () -> registry.execute(List.of(), null, stream));
        assertThrows(NullPointerException.class, () -> registry.execute(List.of(), stream, null));
    }

    @Test
    void executeInteractivePushesView() throws CommandException {
        Cmd marker = Cmd.tick(Duration.ofSeconds(1), at -> new Go("tick"));
        List<CountingView> pushed = new ArrayList<>();
        CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("open").handler(context -> {
            if (context instanceof CommandContext.InteractiveInvocation interactive) {
                CountingView view = new CountingView(marker);
                pushed.add(view);
                interactive.stack().push(view);
            }
            return Cmd.none();
        }).build());

        ViewStack notStarted = new ViewStack();
        assertEquals(Cmd.none(), registry.execute("open", notStarted));
        assertEquals(List.<View>of(pushed.getFirst()), notStarted.views());
        assertEquals(0, pushed.getFirst().entered);

        ViewStack started = new ViewStack();
        PromptView prompt = new PromptView(registry);
        started.push(prompt);
        Cmd ignored = started.init();
        Cmd update = started.update(new Go("open"));
        assertEquals(Cmd.none(), prompt.executed);
        assertEquals(1, pushed.getLast().entered);
        assertTrue(contains(update, marker));
        assertEquals(List.<View>of(prompt, pushed.getLast()), started.views());

        assertThrows(NullPointerException.class, () -> registry.execute((String) null, started));
        assertThrows(NullPointerException.class, () -> registry.execute("open", null));
    }

    @Test
    void executeReturnsHandlerCmd() throws CommandException {
        CommandRegistry registry = new CommandRegistry();
        Cmd quit = Cmd.quit();
        registry.register(Command.named("quit").handler(context -> quit).build());
        assertSame(quit, registry.execute("quit", new ViewStack()));
        PrintStream stream = new PrintStream(new ByteArrayOutputStream());
        assertSame(quit, registry.execute(List.of("quit"), stream, stream));
        CommandException failure = new CommandException("nope");
        registry.register(Command.named("fail").handler(context -> {
            throw failure;
        }).build());
        assertSame(failure, assertThrows(CommandException.class, () -> registry.execute("fail", new ViewStack())));
        registry.register(Command.named("null").handler(context -> null).build());
        assertEquals("handler returned null", assertThrows(NullPointerException.class,
                () -> registry.execute("null", new ViewStack())).getMessage());
    }

    @Test
    void handlerUnregistersItself() throws CommandException {
        CommandRegistry registry = new CommandRegistry();
        List<Boolean> removed = new ArrayList<>();
        registry.register(Command.named("once").handler(context -> {
            removed.add(registry.unregister("once"));
            return Cmd.none();
        }).build());
        assertEquals(Cmd.none(), registry.execute("once", new ViewStack()));
        assertEquals(List.of(true), removed);
        assertEquals(List.of(), registry.commands());
    }

    @Test
    void completerMutatingRegistry() {
        CommandRegistry registry = new CommandRegistry();
        PositionalSpec.Single<String> target = PositionalSpec.single("target").withCompleter(request -> {
            registry.register(named("added" + registry.commands().size()));
            return List.of(Candidate.of("t"));
        });
        registry.register(Command.named("go").positional(target).handler(NONE).build());
        assertEquals(List.of("t"), values(complete(registry, "go ")));
        assertEquals(2, registry.commands().size());
    }

    @Test
    void completeCommandNames() {
        CommandRegistry registry = filled();
        assertEquals(List.of(new Candidate("config", "config", "Show or edit configuration", true)),
                complete(registry, "con"));
        assertEquals(List.of("config", "cfg", "remote", "echo"), values(complete(registry, "")));
        assertEquals(List.of(new Candidate("remote", "remote", "Manage remotes", true)), complete(registry, "re"));
        assertEquals(List.of(), complete(registry, "x"));
    }

    @Test
    void completeAliases() {
        CommandRegistry registry = filled();
        assertEquals(List.of("config", "cfg"), values(complete(registry, "c")));
        assertEquals(List.of("cfg"), values(complete(registry, "cf")));
    }

    @Test
    void completeOptionsAfterDash() {
        CommandRegistry registry = filled();
        assertEquals(List.of(new Candidate("-j", "-j", "machine-readable output", true),
                new Candidate("--json", "--json", "machine-readable output", true),
                new Candidate("--scope", "--scope", "where to write", true)), complete(registry, "config -"));
        assertEquals(List.of("--timeout"), values(complete(registry, "remote -")));
        assertEquals(List.of(), this.keyRequests);
    }

    @Test
    void completeLongOptionsOnly() {
        CommandRegistry registry = filled();
        assertEquals(List.of("--json", "--scope"), values(complete(registry, "config --")));
        assertEquals(List.of("--scope"), values(complete(registry, "cfg --s")));
    }

    @Test
    void completeOptionValue() {
        CommandRegistry registry = filled();
        assertEquals(List.of("user", "project"), values(complete(registry, "config --scope ")));
        assertEquals(List.of("user", "project"), values(complete(registry, "config -j --scope us")));
        assertEquals(2, this.scopeRequests.size());
        assertEquals("", this.scopeRequests.getFirst().word());
        assertEquals("us", this.scopeRequests.getLast().word());
        assertEquals(List.of(), complete(registry, "remote --timeout "));
        assertEquals(List.of("user.name"), values(complete(registry, "config --scope user ")));
    }

    @Test
    void completeInlineValueIsEmpty() {
        CommandRegistry registry = filled();
        assertEquals(List.of(), complete(registry, "config --scope=us"));
        assertEquals(List.of(), this.scopeRequests);
        assertEquals(List.of("user.name"), values(complete(registry, "config --scope=user ")));
    }

    @Test
    void completeRepeatableOptionValue() {
        List<CompletionRequest> tagRequests = new ArrayList<>();
        OptionSpec.Repeatable<String> tag = OptionSpec.repeatable("--tag").withCompleter(recording(tagRequests, "x"));
        CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("t").option(tag).handler(NONE).build());
        assertEquals(List.of("x"), values(complete(registry, "t --tag ")));
        assertEquals(1, tagRequests.size());
        assertEquals("", tagRequests.getFirst().word());
    }

    @Test
    void flagDoesNotShiftPositionalIndex() {
        CommandRegistry registry = filled();
        assertEquals(List.of("user.name"), values(complete(registry, "config --json k")));
        assertEquals("k", this.keyRequests.getLast().word());
        assertEquals(List.of("value-1"), values(complete(registry, "config k --json ")));
        assertEquals(List.of(), complete(registry, "config k v "));
        assertEquals(List.of("user.name"), values(complete(registry, "config ")));
        assertEquals(List.of("user.name"), values(complete(registry, "config -- -")));
    }

    @Test
    void completeUnknownIsEmpty() {
        CommandRegistry registry = filled();
        assertEquals(List.of(), complete(registry, "unknown "));
        assertEquals(List.of(), complete(registry, "remote nope "));
        assertEquals(List.of(), complete(registry, "unknown -"));
    }

    @Test
    void completeSubcommands() {
        CommandRegistry registry = filled();
        assertEquals(List.of("add", "remove", "rm"), values(complete(registry, "remote ")));
        assertEquals(List.of("remove", "rm"), values(complete(registry, "remote --timeout 5 r")));
        assertEquals(List.of(), complete(registry, "remote add "));
    }

    @Test
    void completeRestPositional() {
        CommandRegistry registry = filled();
        assertEquals(List.of("hello"), values(complete(registry, "echo a b ")));
        assertEquals(List.of("hello"), values(complete(registry, "echo h")));
        assertEquals(2, this.wordRequests.size());
        assertEquals(3, this.wordRequests.getFirst().wordIndex());
    }

    @Test
    void completeAfterDoubleDashOnParentIsEmpty() {
        CommandRegistry registry = filled();
        assertEquals(List.of(), complete(registry, "remote -- "));
        assertEquals(List.of(), complete(registry, "remote -- add "));
    }

    @Test
    void completeUsesTextBeforeCursorOnly() {
        CommandRegistry registry = filled();
        assertEquals(List.of("config", "cfg"), values(registry.complete(new CompletionRequest("c --json", 1))));
    }

    @Test
    void nullCompleterResultThrows() {
        CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("x").positional(PositionalSpec.single("a").withCompleter(request -> null))
                .handler(NONE).build());
        NullPointerException e = assertThrows(NullPointerException.class, () -> complete(registry, "x "));
        assertEquals("completer returned null", e.getMessage());
        List<Candidate> withNull = new ArrayList<>();
        withNull.add(null);
        registry.register(Command.named("y").positional(PositionalSpec.single("a").withCompleter(request -> withNull))
                .handler(NONE).build());
        assertThrows(NullPointerException.class, () -> complete(registry, "y "));
        assertThrows(NullPointerException.class, () -> registry.complete(null));
    }

    @NotNull
    private static CommandRegistry dashed(@NotNull final OptionSpec.Flag force,
                                          @NotNull final PositionalSpec.Rest<String> words) {
        CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("add").option(force)
                .option(OptionSpec.repeatable("--tag").withCompleter(recording(new ArrayList<>(), "--force", "-5")))
                .positional(words).handler(NONE).build());
        return registry;
    }

    @Test
    void argumentCompletionLeavesOutValuesTheParserReadsAsOptions() {
        OptionSpec.Flag force = OptionSpec.flag("--force");
        PositionalSpec.Rest<String> words = PositionalSpec.rest("words")
                .withCompleter(recording(new ArrayList<>(), "--force", "plain", "--verbose", "--", "-", "-5", "a-b"));
        CommandRegistry registry = dashed(force, words);
        assertEquals(List.of("plain", "-", "a-b"), values(complete(registry, "add ")));
        assertEquals(List.of("plain", "-", "a-b"), values(complete(registry, "add x --force ")));
    }

    @Test
    void argumentCompletionAfterDoubleDashOffersEveryValue() {
        OptionSpec.Flag force = OptionSpec.flag("--force");
        PositionalSpec.Rest<String> words = PositionalSpec.rest("words")
                .withCompleter(recording(new ArrayList<>(), "--force", "plain", "--", "-5"));
        CommandRegistry registry = dashed(force, words);
        assertEquals(List.of("--force", "plain", "--", "-5"), values(complete(registry, "add -- ")));
        assertEquals(List.of("--force", "plain", "--", "-5"), values(complete(registry, "add -- -")));
    }

    @Test
    void optionValueCompletionOffersValuesWithADash() {
        OptionSpec.Flag force = OptionSpec.flag("--force");
        PositionalSpec.Rest<String> words = PositionalSpec.rest("words");
        CommandRegistry registry = dashed(force, words);
        assertEquals(List.of("--force", "-5"), values(complete(registry, "add --tag ")));
    }

    @Test
    void completedArgumentIsReadAsAnArgument() throws CommandException {
        OptionSpec.Flag force = OptionSpec.flag("--force");
        PositionalSpec.Rest<String> words = PositionalSpec.rest("words")
                .withCompleter(recording(new ArrayList<>(), "--force", "my file"));
        CommandRegistry registry = dashed(force, words);
        for (String line : List.of("add ", "add -- ")) {
            CompletionRequest request = new CompletionRequest(line, line.length());
            for (Candidate candidate : registry.complete(request)) {
                String completed = request.apply(candidate).line();
                ParsedArgs args = registry.parse(completed);
                assertEquals(List.of(candidate.value()), args.values(words), completed);
                assertFalse(args.flag(force), completed);
            }
        }
        assertEquals("add -- --force ",
                new CompletionRequest("add -- ", 7).apply(complete(registry, "add -- ").getFirst()).line());
    }

    @NotNull
    private static CommandException executeFailure(@NotNull final CommandRegistry registry,
                                                   @NotNull final String... args) {
        final PrintStream stream = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
        return assertThrows(CommandException.class, () -> registry.execute(List.of(args), stream, stream));
    }

    @Test
    @DisplayName("an unknown command with control characters is repeated with escapes")
    void unknownCommandIsRepeatedWithEscapes() {
        final CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("add").handler(NONE).build());

        final CommandException e = executeFailure(registry, "x\u001B]0;title\u0007");

        assertEquals("unknown command 'x\\u001B]0;title\\u0007'", e.getMessage());
    }

    @Test
    @DisplayName("an invalid value with control characters is repeated with escapes, also in the converter's text")
    void invalidValueIsRepeatedWithEscapes() {
        final CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("add").positional(PositionalSpec.single("n", Integer::parseInt))
                .handler(NONE).build());

        final CommandException e = executeFailure(registry, "add", "\u001B[2J%s");

        assertEquals("invalid value '\\u001B[2J%s' for argument <n>: For input string: \"\\u001B[2J%s\"",
                e.getMessage());
    }

    @Test
    @DisplayName("an unknown option with a C1 control is repeated with escapes")
    void unknownOptionIsRepeatedWithEscapes() {
        final CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("add").handler(NONE).build());

        final CommandException e = executeFailure(registry, "add", "--\u009B31m");

        assertEquals("unknown option '--\\u009B31m' for 'add'", e.getMessage());
    }

    @Test
    @DisplayName("an unexpected argument with a line separator is repeated with escapes")
    void unexpectedArgumentIsRepeatedWithEscapes() {
        final CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("add").handler(NONE).build());

        final CommandException e = executeFailure(registry, "add", "a\u2028b");

        assertEquals("unexpected argument 'a\\u2028b' for 'add'", e.getMessage());
    }
}
