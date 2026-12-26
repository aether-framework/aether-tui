package de.splatgames.aether.tui.command;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import de.splatgames.aether.tui.core.Cmd;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Fuzzes the command layer: tokenizing and parsing a typed line, and completing it.
 *
 * <p>Without the profile {@code fuzz} each test repeats only its saved inputs.</p>
 */
class CommandLineFuzzTest {

    @NotNull
    private static final CommandHandler NONE = context -> Cmd.none();

    @NotNull
    private static final OptionSpec.Flag VERBOSE = OptionSpec.flag("-v").withAliases("--verbose");
    @NotNull
    private static final OptionSpec.Value<LocalDate> DUE = OptionSpec.value("--due", LocalDate::parse);
    @NotNull
    private static final OptionSpec.Value<Integer> COUNT = OptionSpec.value("--count", Integer::parseInt)
            .withAliases("-c");
    @NotNull
    private static final OptionSpec.Repeatable<Duration> WAIT = OptionSpec.repeatable("--wait", Duration::parse);
    @NotNull
    private static final OptionSpec.Repeatable<String> TAG = OptionSpec.repeatable("--tag");
    @NotNull
    private static final PositionalSpec.Single<LocalTime> AT =
            PositionalSpec.single("at", LocalTime::parse).withRequired(false);
    @NotNull
    private static final PositionalSpec.Rest<String> TITLE = PositionalSpec.rest("title");
    @NotNull
    private static final PositionalSpec.Single<ZoneId> ZONE = PositionalSpec.single("zone", ZoneId::of);

    @NotNull
    private static final CommandRegistry REGISTRY = registry();

    @NotNull
    private static CommandRegistry registry() {
        CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("plan").alias("p").option(VERBOSE).option(DUE).option(COUNT).option(WAIT)
                .option(TAG).positional(AT).positional(TITLE).handler(NONE).build());
        CommandSpec set = Command.named("set").positional(ZONE).handler(NONE).build();
        registry.register(Command.named("zone").option(TAG).subcommand(set).build());
        return registry;
    }

    @FuzzTest(maxDuration = "30s")
    void anyLineParsesOrIsReportedAsCommandException(@NotNull final FuzzedDataProvider data) {
        final String line = data.consumeRemainingAsString();
        final ParsedArgs args;
        try {
            args = REGISTRY.parse(line);
        } catch (final CommandException e) {
            assertNotNull(e.getMessage());
            return;
        }
        final List<String> tags = args.values(TAG);
        assertThrows(UnsupportedOperationException.class, () -> tags.add("x"));
        if (args.command().name().equals("plan")) {
            final List<String> title = args.values(TITLE);
            assertThrows(UnsupportedOperationException.class, () -> title.add("x"));
            assertThrows(UnsupportedOperationException.class, () -> args.values(WAIT).clear());
        }
    }

    @FuzzTest(maxDuration = "30s")
    void applyingACandidateInsertsExactlyItsValue(@NotNull final FuzzedDataProvider data) {
        final String value = data.consumeString(40);
        final boolean complete = data.consumeBoolean();
        final String line = data.consumeRemainingAsString();
        final int cursor = cursorIn(line, data.consumeInt());
        final CompletionRequest request = new CompletionRequest(line, cursor);
        assertTrue(request.wordStart() <= cursor);

        final CompletionRequest applied = request.apply(new Candidate(value, value, "", complete));
        assertInsertedAsOneWord(request, applied, value, complete);
    }

    @FuzzTest(maxDuration = "30s")
    void completedArgumentIsReadAsAnArgument(@NotNull final FuzzedDataProvider data) {
        final List<Candidate> offered = new ArrayList<>();
        final int count = data.consumeInt(0, 4);
        for (int index = 0; index < count; index++) {
            offered.add(Candidate.of(data.consumeString(20)));
        }
        final String line = data.consumeRemainingAsString();
        checkCompletedArguments(offered, line);
    }

    /**
     * Completes {@code line} at its end with a registry whose completers offer {@code offered}, and
     * checks every candidate it returns: inserted, it is one word equal to its value, and when the
     * rest argument was completed it is read as one more argument of it.
     */
    static void checkCompletedArguments(@NotNull final List<Candidate> offered, @NotNull final String line) {
        final List<CompletionRequest> restAsked = new ArrayList<>();
        final OptionSpec.Flag verbose = OptionSpec.flag("--verbose");
        final OptionSpec.Repeatable<String> tag = OptionSpec.repeatable("--tag").withCompleter(request -> offered);
        final PositionalSpec.Rest<String> words = PositionalSpec.rest("words").withCompleter(request -> {
            restAsked.add(request);
            return offered;
        });
        final CommandRegistry registry = new CommandRegistry();
        registry.register(Command.named("add").option(verbose).option(tag).positional(words).handler(NONE).build());

        final CompletionRequest request = new CompletionRequest(line, line.length());
        final List<Candidate> candidates = registry.complete(request);
        for (final Candidate candidate : candidates) {
            final CompletionRequest applied = request.apply(candidate);
            assertInsertedAsOneWord(request, applied, candidate.value(), candidate.complete());
            if (restAsked.isEmpty()) {
                continue;
            }
            final ParsedArgs before;
            try {
                before = registry.parse(line.substring(0, request.wordStart()));
            } catch (final CommandException e) {
                continue;
            }
            final ParsedArgs after;
            try {
                after = registry.parse(applied.line());
            } catch (final CommandException e) {
                throw new AssertionError(
                        "completed line [" + applied.line() + "] does not parse: " + e.getMessage(), e);
            }
            final List<String> expected = new ArrayList<>(before.values(words));
            expected.add(candidate.value());
            assertEquals(expected, after.values(words), applied.line());
            assertEquals(before.flag(verbose), after.flag(verbose), applied.line());
            assertEquals(before.values(tag), after.values(tag), applied.line());
        }
        if (!restAsked.isEmpty() && !request.words().contains("--")) {
            for (final Candidate candidate : candidates) {
                final String value = candidate.value();
                assertFalse(value.length() >= 2 && value.charAt(0) == '-', value);
            }
        }
    }

    /**
     * Checks that the text before the new cursor reads as the old words followed by exactly
     * {@code value}, finished by a separator if the candidate was complete.
     */
    static void assertInsertedAsOneWord(@NotNull final CompletionRequest request,
                                        @NotNull final CompletionRequest applied, @NotNull final String value,
                                        final boolean complete) {
        final LineTokenizer.Scan scan = LineTokenizer.scan(applied.line().substring(0, applied.cursor()));
        final List<String> expected = new ArrayList<>(request.words());
        expected.add(value);
        final String context = "[" + request.line() + "] at " + request.cursor() + " -> [" + applied.line() + "]";
        assertEquals(expected, scan.tokens(), context);
        assertEquals(!complete, scan.endsInToken(), context);
        assertTrue(applied.line().startsWith(request.line().substring(0, request.wordStart())), context);
        assertTrue(applied.line().endsWith(request.line().substring(request.cursor())), context);
    }

    /**
     * Turns any int into a cursor position of {@code line} that does not split a surrogate pair.
     */
    static int cursorIn(@NotNull final String line, final int any) {
        int cursor = Math.floorMod(any, line.length() + 1);
        if (cursor > 0 && cursor < line.length() && Character.isHighSurrogate(line.charAt(cursor - 1))
                && Character.isLowSurrogate(line.charAt(cursor))) {
            cursor--;
        }
        return cursor;
    }
}
