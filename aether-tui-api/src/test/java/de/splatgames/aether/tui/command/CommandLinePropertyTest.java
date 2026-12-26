package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.core.Cmd;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rules of the command layer that hold for every input, checked on seeded random inputs.
 *
 * <p>Each failure names its seed, so it can be repeated by running that seed alone.</p>
 */
class CommandLinePropertyTest {

    private static final int SEEDS = 500;

    @NotNull
    private static final CommandHandler NONE = context -> Cmd.none();

    // Characters a generated word is made of: dashes and equal signs where the grammar looks for
    // them, quotes, backslashes and white space for the tokenizer, and a surrogate pair.
    @NotNull
    private static final String[] PIECES = {"a", "b", "z", "0", "7", "-", "--", "=", " ", "\t", "\"", "'", "\\",
        "é", "\uD83D\uDE00", "/", "."};

    @NotNull
    private static String word(@NotNull final SplittableRandom random, final int maxPieces) {
        final StringBuilder word = new StringBuilder();
        final int pieces = random.nextInt(maxPieces + 1);
        for (int index = 0; index < pieces; index++) {
            word.append(PIECES[random.nextInt(PIECES.length)]);
        }
        return word.toString();
    }

    @Test
    void everyOperandAndRepeatedValueIsKeptInOrder() throws CommandException {
        final OptionSpec.Flag verbose = OptionSpec.flag("-v");
        final OptionSpec.Repeatable<String> tag = OptionSpec.repeatable("--tag");
        final PositionalSpec.Rest<String> words = PositionalSpec.rest("words");
        final CommandSpec add = Command.named("add").option(verbose).option(tag).positional(words).handler(NONE)
                .build();
        for (int seed = 0; seed < SEEDS; seed++) {
            final SplittableRandom random = new SplittableRandom(seed);
            final List<String> arguments = new ArrayList<>();
            final List<String> operands = new ArrayList<>();
            final List<String> tags = new ArrayList<>();
            boolean flag = false;
            boolean endOfOptions = false;
            final int steps = random.nextInt(60);
            for (int step = 0; step < steps; step++) {
                final String text = word(random, 4);
                final int kind = random.nextInt(10);
                if (!endOfOptions && kind == 0 && !flag) {
                    arguments.add("-v");
                    flag = true;
                } else if (!endOfOptions && kind == 1) {
                    arguments.add("--tag");
                    arguments.add(text);
                    tags.add(text);
                } else if (!endOfOptions && kind == 2) {
                    arguments.add("--tag=" + text);
                    tags.add(text);
                } else if (!endOfOptions && kind == 3) {
                    arguments.add("--");
                    endOfOptions = true;
                } else if (endOfOptions || text.length() < 2 || text.charAt(0) != '-') {
                    arguments.add(text);
                    operands.add(text);
                }
            }
            final ParsedArgs args = add.parse(arguments);
            final String context = "seed " + seed + ": " + arguments;
            assertEquals(operands, args.values(words), context);
            assertEquals(tags, args.values(tag), context);
            assertEquals(flag, args.flag(verbose), context);
            assertThrows(UnsupportedOperationException.class, () -> args.values(words).add("x"), context);
            assertThrows(UnsupportedOperationException.class, () -> args.values(tag).add("x"), context);
        }
    }

    @Test
    void aRejectedValueIsAlwaysReportedAsCommandException() {
        final CommandSpec plan = Command.named("plan").option(OptionSpec.value("--due", LocalDate::parse))
                .option(OptionSpec.repeatable("--for", Duration::parse))
                .option(OptionSpec.value("--count", Integer::parseInt))
                .positional(PositionalSpec.single("zone", ZoneId::of)).handler(NONE).build();
        final String[] options = {"--due", "--for", "--count"};
        final String[] near = {"2026-12-31", "2026-02-30", "PT5M", "P1D", "12", "-3", "UTC", "Europe/Berlin",
            "GMT+01:00", "Mars/Base", "+25:00", ""};
        for (int seed = 0; seed < SEEDS; seed++) {
            final SplittableRandom random = new SplittableRandom(seed);
            final String value = random.nextBoolean() ? near[random.nextInt(near.length)] : word(random, 6);
            final List<String> arguments = random.nextBoolean()
                    ? List.of(options[random.nextInt(options.length)], value, "UTC")
                    : List.of("--", value);
            try {
                plan.parse(arguments);
            } catch (final CommandException e) {
                final Throwable cause = e.getCause();
                assertTrue(cause == null || cause instanceof IllegalArgumentException
                        || cause instanceof DateTimeException, "seed " + seed + ": " + arguments + " -> " + cause);
            } catch (final RuntimeException e) {
                throw new AssertionError("seed " + seed + ": " + arguments + " escaped as " + e, e);
            }
        }
    }

    @Test
    void aCompletedArgumentIsReadAsAnArgument() {
        final String[] starts = {"add ", "add x ", "add -- ", "add --verbose ", "add --tag t ", "add --tag ", "add y",
            "add -", "add -- -", "add \"q ", "ad", ""};
        final String[] dashed = {"--verbose", "--tag", "--", "-", "-5", "--x=y", "-v", "--verbose=1"};
        for (int seed = 0; seed < SEEDS; seed++) {
            final SplittableRandom random = new SplittableRandom(seed);
            final List<Candidate> offered = new ArrayList<>();
            final int count = 1 + random.nextInt(4);
            for (int index = 0; index < count; index++) {
                final String value = random.nextBoolean() ? dashed[random.nextInt(dashed.length)] : word(random, 5);
                offered.add(new Candidate(value, value, "", random.nextInt(4) != 0));
            }
            final String line = starts[random.nextInt(starts.length)] + (random.nextBoolean() ? "" : word(random, 3));
            try {
                CommandLineFuzzTest.checkCompletedArguments(offered, line);
            } catch (final AssertionError e) {
                throw new AssertionError("seed " + seed + ": line [" + line + "], offered " + offered, e);
            }
        }
    }

    @Test
    void applyingAnyCandidateAtAnyCursorInsertsExactlyItsValue() {
        for (int seed = 0; seed < SEEDS; seed++) {
            final SplittableRandom random = new SplittableRandom(seed);
            final String line = word(random, 12);
            final int cursor = CommandLineFuzzTest.cursorIn(line, random.nextInt());
            final String value = word(random, 5);
            final boolean complete = random.nextBoolean();
            final CompletionRequest request = new CompletionRequest(line, cursor);
            try {
                CommandLineFuzzTest.assertInsertedAsOneWord(request,
                        request.apply(new Candidate(value, value, "", complete)), value, complete);
            } catch (final AssertionError e) {
                throw new AssertionError("seed " + seed, e);
            }
        }
    }
}
