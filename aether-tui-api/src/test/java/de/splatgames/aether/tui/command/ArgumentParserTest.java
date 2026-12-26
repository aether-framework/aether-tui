package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.core.Cmd;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the argument grammar through {@link CommandSpec#parse(List)}.
 */
class ArgumentParserTest {

    @NotNull
    private static final CommandHandler HANDLER = context -> Cmd.none();

    // A million values: copying the earlier values for each new one took about half an hour, so a
    // limit of minutes tells a linear parser from the old one without depending on a fast machine.
    private static final int MANY = 1_000_000;

    @NotNull
    private static final OptionSpec.Flag JSON = OptionSpec.flag("-j").withAliases("--json");
    @NotNull
    private static final OptionSpec.Value<String> THEME = OptionSpec.value("-t").withAliases("--theme");
    @NotNull
    private static final OptionSpec.Value<Integer> COUNT = OptionSpec.value("--count", Integer::parseInt);
    @NotNull
    private static final OptionSpec.Repeatable<String> TAG = OptionSpec.repeatable("--tag");
    @NotNull
    private static final PositionalSpec.Single<String> KEY = PositionalSpec.single("key");
    @NotNull
    private static final PositionalSpec.Single<String> VALUE =
            PositionalSpec.single("value").withRequired(false);

    @NotNull
    private static final CommandSpec CONFIG = Command.named("config").option(JSON).option(THEME)
            .option(COUNT).option(TAG).positional(KEY).positional(VALUE).handler(HANDLER).build();

    @NotNull
    private static final OptionSpec.Flag VERBOSE = OptionSpec.flag("-v").withAliases("--verbose");
    @NotNull
    private static final PositionalSpec.Single<String> NAME = PositionalSpec.single("name");
    @NotNull
    private static final CommandSpec ADD = Command.named("add").positional(NAME).handler(HANDLER).build();
    @NotNull
    private static final CommandSpec REMOTE = Command.named("remote").option(VERBOSE).subcommand(ADD).build();

    @NotNull
    private static ParsedArgs parse(@NotNull final CommandSpec spec, @NotNull final String... arguments)
            throws CommandException {
        return spec.parse(List.of(arguments));
    }

    @NotNull
    private static CommandException failure(@NotNull final CommandSpec spec, @NotNull final String... arguments) {
        return assertThrows(CommandException.class, () -> spec.parse(List.of(arguments)));
    }

    @Test
    void valueTakesNextTokenEvenIfOptionLike() throws CommandException {
        ParsedArgs args = parse(CONFIG, "k", "--theme", "--json");
        assertEquals(Optional.of("--json"), args.value(THEME));
        assertFalse(args.flag(JSON));
        assertEquals(Optional.of("--"), parse(CONFIG, "-t", "--", "k").value(THEME));
        assertEquals(Optional.of("k"), parse(CONFIG, "-t", "--", "k").value(KEY));
    }

    @Test
    void valueMissingAtEnd() {
        CommandException e = failure(CONFIG, "k", "--theme");
        assertEquals("option '--theme' requires a value", e.getMessage());
        assertEquals(List.of(CONFIG), e.path());
        assertEquals("option '--tag' requires a value", failure(CONFIG, "k", "--tag").getMessage());
    }

    @Test
    void inlineEmptyValue() throws CommandException {
        assertEquals(Optional.of(""), parse(CONFIG, "k", "--theme=").value(THEME));
        assertEquals(Optional.of("a=b"), parse(CONFIG, "k", "--theme=a=b").value(THEME));
        assertEquals(List.of(""), parse(CONFIG, "k", "--tag=").values(TAG));
    }

    @Test
    void flagWithInlineValueThrows() {
        assertEquals("option '--json' does not take a value", failure(CONFIG, "k", "--json=true").getMessage());
        assertEquals("option '--json' does not take a value", failure(CONFIG, "k", "--json=").getMessage());
    }

    @Test
    void shortWithEqualsIsUnknown() {
        CommandException e = failure(CONFIG, "k", "-j=1");
        assertEquals("unknown option '-j=1' for 'config'", e.getMessage());
        assertEquals(List.of(CONFIG), e.path());
    }

    @Test
    void noClustering() {
        CommandSpec flags = Command.named("flags").option(OptionSpec.flag("-a")).option(OptionSpec.flag("-b"))
                .handler(HANDLER).build();
        assertEquals("unknown option '-ab' for 'flags'", failure(flags, "-ab").getMessage());
    }

    @Test
    void noAbbreviation() {
        assertEquals("unknown option '--verb' for 'remote'", failure(REMOTE, "--verb", "add", "x").getMessage());
        assertEquals("unknown option '--js' for 'config'", failure(CONFIG, "--js", "k").getMessage());
        assertEquals("unknown option '--nope' for 'config'", failure(CONFIG, "k", "--nope=1").getMessage());
    }

    @Test
    void loneDashIsOperand() throws CommandException {
        assertEquals(Optional.of("-"), parse(CONFIG, "-").value(KEY));
    }

    @Test
    void doubleDashEndsOptions() throws CommandException {
        ParsedArgs args = parse(CONFIG, "--", "--json");
        assertEquals(Optional.of("--json"), args.value(KEY));
        assertFalse(args.flag(JSON));
    }

    @Test
    void secondDoubleDashIsOperand() throws CommandException {
        ParsedArgs args = parse(CONFIG, "--", "--", "-x");
        assertEquals(Optional.of("--"), args.value(KEY));
        assertEquals(Optional.of("-x"), args.value(VALUE));
    }

    @Test
    void repeatedValueThrows() {
        assertEquals("option '--theme' given more than once",
                failure(CONFIG, "k", "--theme", "a", "--theme", "b").getMessage());
    }

    @Test
    void repeatedViaAliasThrows() {
        assertEquals("option '--theme' given more than once",
                failure(CONFIG, "k", "-t", "a", "--theme", "b").getMessage());
        assertEquals("option '-t' given more than once", failure(CONFIG, "k", "--theme=a", "-t").getMessage());
    }

    @Test
    void repeatedFlagThrows() {
        assertEquals("option '-j' given more than once", failure(CONFIG, "k", "-j", "-j").getMessage());
        assertEquals("option '--json' given more than once", failure(CONFIG, "-j", "k", "--json").getMessage());
    }

    @Test
    void repeatableCollectsInOrder() throws CommandException {
        assertEquals(List.of("a", "b", "c"), parse(CONFIG, "--tag", "a", "k", "--tag=b", "--tag", "c").values(TAG));
    }

    @Test
    void optionsPermuteWithOperands() throws CommandException {
        ParsedArgs args = parse(CONFIG, "key", "--json", "value", "--count", "3");
        assertEquals(Optional.of("key"), args.value(KEY));
        assertEquals(Optional.of("value"), args.value(VALUE));
        assertTrue(args.flag(JSON));
        assertEquals(Optional.of(3), args.value(COUNT));
    }

    @Test
    void parentOptionsOnlyBeforeSubcommand() throws CommandException {
        ParsedArgs args = parse(REMOTE, "--verbose", "add", "x");
        assertTrue(args.flag(VERBOSE));
        assertEquals(Optional.of("x"), args.value(NAME));
        assertEquals(List.of(REMOTE, ADD), args.path());

        CommandException e = failure(REMOTE, "add", "x", "--verbose");
        assertEquals("unknown option '--verbose' for 'remote add'", e.getMessage());
        assertEquals(List.of(REMOTE, ADD), e.path());
    }

    @Test
    void missingSubcommand() {
        CommandException e = failure(REMOTE);
        assertEquals("missing subcommand for 'remote'", e.getMessage());
        assertEquals(List.of(REMOTE), e.path());
        assertEquals("missing subcommand for 'remote'", failure(REMOTE, "-v").getMessage());
    }

    @Test
    void unknownSubcommand() {
        CommandException e = failure(REMOTE, "nope");
        assertEquals("unknown subcommand 'nope' for 'remote'", e.getMessage());
        assertEquals(List.of(REMOTE), e.path());
    }

    @Test
    void parentHandlerRunsWithoutSubcommand() throws CommandException {
        CommandSpec group = Command.named("remote").option(VERBOSE).subcommand(ADD).handler(HANDLER).build();
        ParsedArgs args = parse(group, "-v");
        assertEquals(List.of(group), args.path());
        assertSame(HANDLER, args.handler());
        assertTrue(args.flag(VERBOSE));
    }

    @Test
    void operandAfterDoubleDashOnParentThrows() {
        CommandException e = failure(REMOTE, "--", "add");
        assertEquals("unexpected argument 'add' for 'remote'", e.getMessage());
        assertEquals(List.of(REMOTE), e.path());
    }

    @Test
    void converterIaeBecomesCommandExceptionWithCause() {
        CommandException e = failure(CONFIG, "k", "--count", "abc");
        assertEquals("invalid value 'abc' for option '--count': For input string: \"abc\"", e.getMessage());
        assertInstanceOf(NumberFormatException.class, e.getCause());
        assertEquals(List.of(CONFIG), e.path());

        CommandSpec numbers = Command.named("sum").positional(PositionalSpec.rest("n", Integer::parseInt))
                .handler(HANDLER).build();
        CommandException positional = failure(numbers, "1", "x");
        assertEquals("invalid value 'x' for argument <n>: For input string: \"x\"", positional.getMessage());
        assertInstanceOf(NumberFormatException.class, positional.getCause());
    }

    @Test
    void converterIaeWithoutMessage() {
        IllegalArgumentException cause = new IllegalArgumentException();
        CommandSpec spec = Command.named("x").option(OptionSpec.value("--v", text -> {
            throw cause;
        })).handler(HANDLER).build();
        CommandException e = failure(spec, "--v", "text");
        assertEquals("invalid value 'text' for option '--v'", e.getMessage());
        assertSame(cause, e.getCause());
    }

    @Test
    void converterOtherExceptionPropagates() {
        IllegalStateException boom = new IllegalStateException("boom");
        CommandSpec failing = Command.named("x").positional(PositionalSpec.single("a", text -> {
            throw boom;
        })).handler(HANDLER).build();
        assertSame(boom, assertThrows(IllegalStateException.class, () -> parse(failing, "v")));
    }

    @Test
    void dateConverterRejectionIsReportedForAnArgument() {
        CommandSpec due = Command.named("due").positional(PositionalSpec.single("day", LocalDate::parse))
                .handler(HANDLER).build();
        CommandException e = failure(due, "tomorrow");
        assertEquals("invalid value 'tomorrow' for argument <day>: Text 'tomorrow' could not be parsed at index 0",
                e.getMessage());
        assertEquals(List.of(due), e.path());
        assertInstanceOf(DateTimeParseException.class, e.getCause());
    }

    @Test
    void dateConverterRejectionIsReportedForAnOption() {
        CommandSpec plan = Command.named("plan").option(OptionSpec.value("--due", LocalDate::parse))
                .handler(HANDLER).build();
        CommandException e = failure(plan, "--due", "tomorrow");
        assertEquals("invalid value 'tomorrow' for option '--due': Text 'tomorrow' could not be parsed at index 0",
                e.getMessage());
        assertInstanceOf(DateTimeParseException.class, e.getCause());
        assertEquals("invalid value '2026-02-30' for option '--due': Text '2026-02-30' could not be parsed: "
                + "Invalid date 'FEBRUARY 30'", failure(plan, "--due=2026-02-30").getMessage());
    }

    @Test
    void javaTimeRejectionIsReportedForEveryKindOfValue() {
        CommandSpec wait = Command.named("wait").option(OptionSpec.value("--for", Duration::parse))
                .option(OptionSpec.repeatable("--zone", ZoneId::of))
                .positional(PositionalSpec.rest("at", LocalTime::parse)).handler(HANDLER).build();
        CommandException value = failure(wait, "--for", "soon");
        assertEquals("invalid value 'soon' for option '--for': Text cannot be parsed to a Duration",
                value.getMessage());
        assertInstanceOf(DateTimeParseException.class, value.getCause());

        // ZoneId.of rejects with a DateTimeException that is not a DateTimeParseException
        CommandException zone = failure(wait, "--zone", "UTC", "--zone", "Mars/Base");
        assertEquals("invalid value 'Mars/Base' for option '--zone': Unknown time-zone ID: Mars/Base",
                zone.getMessage());
        assertInstanceOf(DateTimeException.class, zone.getCause());

        CommandException rest = failure(wait, "10:00", "noon");
        assertEquals("invalid value 'noon' for argument <at>: Text 'noon' could not be parsed at index 0",
                rest.getMessage());
    }

    @Test
    void javaTimeConvertersAcceptValidText() throws CommandException {
        PositionalSpec.Single<LocalDate> day = PositionalSpec.single("day", LocalDate::parse);
        OptionSpec.Value<Duration> wait = OptionSpec.value("--for", Duration::parse);
        CommandSpec due = Command.named("due").option(wait).positional(day).handler(HANDLER).build();
        ParsedArgs args = parse(due, "2026-12-31", "--for=PT5M");
        assertEquals(Optional.of(LocalDate.of(2026, 12, 31)), args.value(day));
        assertEquals(Optional.of(Duration.ofMinutes(5)), args.value(wait));
    }

    @Test
    void converterNullThrowsNpe() {
        CommandSpec option = Command.named("x").option(OptionSpec.value("--v", text -> null)).handler(HANDLER).build();
        assertEquals("converter returned null for '--v'",
                assertThrows(NullPointerException.class, () -> parse(option, "--v", "a")).getMessage());
        CommandSpec positional = Command.named("x").positional(PositionalSpec.single("n", text -> null))
                .handler(HANDLER).build();
        assertEquals("converter returned null for 'n'",
                assertThrows(NullPointerException.class, () -> parse(positional, "a")).getMessage());
    }

    @Test
    void missingRequiredOptionOnParentReportedWithParentPath() {
        CommandSpec run = Command.named("run").positional(PositionalSpec.single("task")).handler(HANDLER).build();
        CommandSpec deploy = Command.named("deploy").option(OptionSpec.value("--env").withAliases("-e")
                .withRequired(true)).subcommand(run).build();
        CommandException e = failure(deploy, "run", "--bogus");
        assertEquals("missing required option '--env' for 'deploy'", e.getMessage());
        assertEquals(List.of(deploy), e.path());

        CommandSpec leaf = Command.named("login").option(OptionSpec.value("--user").withRequired(true))
                .handler(HANDLER).build();
        assertEquals("missing required option '--user' for 'login'", failure(leaf).getMessage());
    }

    @Test
    void missingRequiredArguments() {
        CommandException e = failure(CONFIG, "--json");
        assertEquals("missing required argument <key> for 'config'", e.getMessage());
        assertEquals(List.of(CONFIG), e.path());
        CommandSpec echo = Command.named("echo").positional(PositionalSpec.rest("words").withRequired(true))
                .handler(HANDLER).build();
        assertEquals("missing required argument <words> for 'echo'", failure(echo).getMessage());
    }

    @Test
    void requiredOptionsCheckedBeforeArguments() {
        CommandSpec spec = Command.named("x").option(OptionSpec.value("--a").withRequired(true))
                .positional(PositionalSpec.single("b")).handler(HANDLER).build();
        assertEquals("missing required option '--a' for 'x'", failure(spec).getMessage());
    }

    @Test
    void optionalSingleThenRest() throws CommandException {
        PositionalSpec.Single<String> first = PositionalSpec.single("first").withRequired(false);
        PositionalSpec.Rest<String> rest = PositionalSpec.rest("rest");
        CommandSpec spec = Command.named("x").positional(first).positional(rest).handler(HANDLER).build();
        ParsedArgs full = parse(spec, "a", "b", "c");
        assertEquals(Optional.of("a"), full.value(first));
        assertEquals(List.of("b", "c"), full.values(rest));
        ParsedArgs none = parse(spec);
        assertEquals(Optional.empty(), none.value(first));
        assertEquals(List.of(), none.values(rest));
        PositionalSpec.Single<String> withDefault = first.withDefault("d");
        CommandSpec defaulted = Command.named("y").positional(withDefault).positional(rest).handler(HANDLER).build();
        assertEquals(Optional.of("d"), parse(defaulted).value(withDefault));
    }

    @Test
    void extraOperandThrows() {
        CommandException e = failure(CONFIG, "k", "v", "x");
        assertEquals("unexpected argument 'x' for 'config'", e.getMessage());
        assertEquals(List.of(CONFIG), e.path());
        CommandSpec quit = Command.named("quit").handler(HANDLER).build();
        assertEquals("unexpected argument 'now' for 'quit'", failure(quit, "now").getMessage());
    }

    @Test
    void emptyTokenIsOperand() throws CommandException {
        ParsedArgs args = parse(CONFIG, "", "--theme", "");
        assertEquals(Optional.of(""), args.value(KEY));
        assertEquals(Optional.of(""), args.value(THEME));
    }

    @Test
    void defaultsApplied() throws CommandException {
        OptionSpec.Value<Integer> times = OptionSpec.value("--times", Integer::parseInt).withDefault(1);
        PositionalSpec.Single<String> branch = PositionalSpec.single("branch").withDefault("main");
        CommandSpec spec = Command.named("x").option(times).positional(branch).handler(HANDLER).build();
        ParsedArgs defaults = parse(spec);
        assertEquals(Optional.of(1), defaults.value(times));
        assertEquals(Optional.of("main"), defaults.value(branch));
        ParsedArgs given = parse(spec, "--times", "4", "dev");
        assertEquals(Optional.of(4), given.value(times));
        assertEquals(Optional.of("dev"), given.value(branch));
    }

    @Test
    void exceptionPathIsPathAtError() {
        CommandException leaf = failure(REMOTE, "add");
        assertEquals("missing required argument <name> for 'remote add'", leaf.getMessage());
        assertEquals(List.of(REMOTE, ADD), leaf.path());
        CommandException root = failure(REMOTE, "--bogus", "add");
        assertEquals(List.of(REMOTE), root.path());
    }

    @Test
    void exactMessages() {
        assertEquals("unexpected argument 'y' for 'remote add'", failure(REMOTE, "add", "x", "y").getMessage());
        assertEquals("unknown option '-x' for 'remote add'", failure(REMOTE, "add", "-x").getMessage());
    }

    @Test
    void nullArgumentsThrow() {
        assertThrows(NullPointerException.class, () -> CONFIG.parse(null));
        List<String> withNull = new ArrayList<>();
        withNull.add(null);
        assertThrows(NullPointerException.class, () -> CONFIG.parse(withNull));
    }

    @Test
    void absentSlotsAreEmpty() throws CommandException {
        ParsedArgs args = parse(CONFIG, "k");
        assertFalse(args.flag(JSON));
        assertEquals(Optional.empty(), args.value(THEME));
        assertEquals(List.of(), args.values(TAG));
        assertEquals(Optional.empty(), args.value(VALUE));
    }

    @Test
    @Timeout(value = 2, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void restArgumentTakesAMillionWords() throws CommandException {
        PositionalSpec.Rest<String> title = PositionalSpec.rest("title");
        CommandSpec add = Command.named("add").positional(title).handler(HANDLER).build();
        List<String> words = new ArrayList<>(MANY);
        for (int index = 0; index < MANY; index++) {
            words.add("w" + index);
        }
        List<String> values = add.parse(words).values(title);
        assertEquals(words, values);
        assertThrows(UnsupportedOperationException.class, () -> values.add("x"));
    }

    @Test
    @Timeout(value = 2, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void repeatableOptionTakesAMillionValues() throws CommandException {
        OptionSpec.Repeatable<Integer> tag = OptionSpec.repeatable("--tag", Integer::parseInt);
        CommandSpec add = Command.named("add").option(tag).handler(HANDLER).build();
        List<String> arguments = new ArrayList<>(MANY + MANY / 2);
        for (int index = 0; index < MANY; index++) {
            if (index % 2 == 0) {
                arguments.add("--tag=" + index);
            } else {
                arguments.add("--tag");
                arguments.add(Integer.toString(index));
            }
        }
        List<Integer> values = add.parse(arguments).values(tag);
        assertEquals(MANY, values.size());
        for (int index = 0; index < MANY; index++) {
            assertEquals(index, values.get(index));
        }
        assertThrows(UnsupportedOperationException.class, () -> values.add(1));
    }

    @Test
    @Timeout(value = 2, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void typedLineWithAMillionWordsParses() throws CommandException {
        PositionalSpec.Rest<String> title = PositionalSpec.rest("title");
        OptionSpec.Repeatable<String> tag = OptionSpec.repeatable("--tag");
        CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("add").positional(title).option(tag).handler(HANDLER).build());
        ParsedArgs words = registry.parse("add" + " a".repeat(MANY));
        assertEquals(MANY, words.values(title).size());
        assertEquals(List.of("a", "a"), words.values(title).subList(MANY - 2, MANY));
        ParsedArgs tags = registry.parse("add" + " --tag=a".repeat(MANY));
        assertEquals(MANY, tags.values(tag).size());
        assertEquals(List.of(), tags.values(title));
    }

    @Test
    void repeatableOptionOfAGroupKeepsItsValuesAfterTheSubcommand() throws CommandException {
        OptionSpec.Repeatable<String> header = OptionSpec.repeatable("--header");
        PositionalSpec.Rest<String> files = PositionalSpec.rest("file");
        CommandSpec push = Command.named("push").positional(files).handler(HANDLER).build();
        CommandSpec group = Command.named("http").option(header).subcommand(push).build();
        ParsedArgs args = parse(group, "--header", "a", "--header=b", "push", "x", "y");
        assertEquals(List.of("a", "b"), args.values(header));
        assertEquals(List.of("x", "y"), args.values(files));
        assertThrows(UnsupportedOperationException.class, () -> args.values(header).add("c"));
        assertThrows(UnsupportedOperationException.class, () -> args.values(files).clear());
    }

    @Test
    void listValuedConverterResultIsOneValue() throws CommandException {
        PositionalSpec.Single<List<String>> pair = PositionalSpec.single("pair", ArgumentParserTest::mutableSplit);
        PositionalSpec.Rest<List<String>> more = PositionalSpec.rest("more", ArgumentParserTest::mutableSplit);
        CommandSpec spec = Command.named("pairs").positional(pair).positional(more).handler(HANDLER).build();
        ParsedArgs args = parse(spec, "a,b", "c,d", "e");
        List<String> first = args.value(pair).orElseThrow();
        assertEquals(List.of("a", "b"), first);
        assertInstanceOf(ArrayList.class, first);
        assertEquals(List.of(List.of("c", "d"), List.of("e")), args.values(more));
        assertInstanceOf(ArrayList.class, args.values(more).getFirst());
    }

    @NotNull
    private static List<String> mutableSplit(@NotNull final String text) {
        return new ArrayList<>(List.of(text.split(",")));
    }
}
