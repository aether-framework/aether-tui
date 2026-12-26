package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.DateTimeException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Parses the arguments of a command tree into {@link ParsedArgs}.
 *
 * <p>One algorithm serves process arguments and typed lines alike, so a command behaves the same
 * in both frontends. It follows GNU {@code getopt_long} where the two overlap: options and operands
 * may be mixed, a value option takes the next argument unconditionally, {@code --} ends the
 * options, and a lone {@code -} is an operand. It deliberately has no clustering of short options,
 * no attached short values, no abbreviations and no negatable flags; the options of a group are
 * accepted only before its subcommand name.</p>
 *
 * <p>Parsing takes time linear in the number of arguments: the values of a repeatable option or a
 * rest argument are collected in one list per slot, which is made unmodifiable once, when the
 * result is built.</p>
 *
 * <p>Stateless; safe to use from any thread, as far as the converters it runs are.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
final class ArgumentParser {

    /**
     * Prevents instantiation of this utility class.
     */
    private ArgumentParser() {
    }

    /**
     * Parses arguments against a root command.
     *
     * <p>Errors are reported in this order of detection: while reading the arguments from left to
     * right (unknown options, repeated options, missing option values, invalid values, unexpected or
     * unknown operands); when descending into a subcommand, the required options of the command
     * being left; at the end, the required options of the selected command, then its required
     * arguments, then a missing subcommand.</p>
     *
     * @param root      the root command; must not be {@code null}
     * @param arguments the arguments after the root's own name; must not be {@code null} nor
     *                  contain {@code null}
     * @return the parse result; never {@code null}
     * @throws NullPointerException if an argument or element is {@code null}, or a converter returns
     *                              {@code null} ({@code converter returned null for '<name>'})
     * @throws CommandException     if the arguments do not match the command tree; its path is the
     *                              command path at the point of the error
     */
    @NotNull
    static ParsedArgs parse(@NotNull final CommandSpec root, @NotNull final List<String> arguments)
            throws CommandException {
        Objects.requireNonNull(root, "root");
        final List<String> tokens = List.copyOf(Objects.requireNonNull(arguments, "arguments"));

        final List<CommandSpec> path = new ArrayList<>();
        final List<Object[]> optionValues = new ArrayList<>();
        CommandSpec spec = root;
        path.add(spec);
        Object[] options = new Object[spec.options().size()];
        optionValues.add(options);
        Object[] positionals = new Object[spec.positionals().size()];
        boolean endOfOptions = false;
        int operandCount = 0;

        for (int index = 0; index < tokens.size(); index++) {
            final String token = tokens.get(index);
            if (!endOfOptions && token.equals("--")) {
                endOfOptions = true;
                continue;
            }
            if (!endOfOptions && token.length() >= 2 && token.charAt(0) == '-') {
                final int equals = token.startsWith("--") ? token.indexOf('=') : -1;
                final String name = equals >= 0 ? token.substring(0, equals) : token;
                final String inline = equals >= 0 ? token.substring(equals + 1) : null;
                final int slot = optionIndex(spec, name);
                if (slot < 0) {
                    throw new CommandException("unknown option '" + name + "' for '" + text(path) + "'", path);
                }
                switch (spec.options().get(slot)) {
                    case OptionSpec.Flag flag -> {
                        if (inline != null) {
                            throw new CommandException("option '" + name + "' does not take a value", path);
                        }
                        requireNotGiven(options[slot], name, path);
                        options[slot] = true;
                    }
                    case OptionSpec.Value<?> value -> {
                        requireNotGiven(options[slot], name, path);
                        final String text;
                        if (inline != null) {
                            text = inline;
                        } else if (index + 1 < tokens.size()) {
                            index++;
                            text = tokens.get(index);
                        } else {
                            throw new CommandException("option '" + name + "' requires a value", path);
                        }
                        options[slot] = convert(value.converter(), text, "option '" + name + "'", name, path);
                    }
                    case OptionSpec.Repeatable<?> repeatable -> {
                        final String text;
                        if (inline != null) {
                            text = inline;
                        } else if (index + 1 < tokens.size()) {
                            index++;
                            text = tokens.get(index);
                        } else {
                            throw new CommandException("option '" + name + "' requires a value", path);
                        }
                        final Object converted =
                                convert(repeatable.converter(), text, "option '" + name + "'", name, path);
                        options[slot] = appended(options[slot], converted);
                    }
                }
                continue;
            }

            if (!spec.subcommands().isEmpty()) {
                if (endOfOptions) {
                    throw new CommandException(
                            "unexpected argument '" + token + "' for '" + text(path) + "'", path);
                }
                final CommandSpec subcommand = spec.subcommand(token).orElse(null);
                if (subcommand == null) {
                    throw new CommandException(
                            "unknown subcommand '" + token + "' for '" + text(path) + "'", path);
                }
                requireOptions(spec, options, path);
                spec = subcommand;
                path.add(spec);
                options = new Object[spec.options().size()];
                optionValues.add(options);
                positionals = new Object[spec.positionals().size()];
                continue;
            }

            final List<PositionalSpec> declared = spec.positionals();
            final int slot;
            if (operandCount < declared.size() && declared.get(operandCount) instanceof PositionalSpec.Single<?>) {
                slot = operandCount;
            } else if (!declared.isEmpty() && declared.getLast() instanceof PositionalSpec.Rest<?>) {
                slot = declared.size() - 1;
            } else {
                throw new CommandException("unexpected argument '" + token + "' for '" + text(path) + "'", path);
            }
            final PositionalSpec target = declared.get(slot);
            final String what = "argument <" + target.label() + ">";
            switch (target) {
                case PositionalSpec.Single<?> single ->
                        positionals[slot] = convert(single.converter(), token, what, target.label(), path);
                case PositionalSpec.Rest<?> rest ->
                        positionals[slot] = appended(positionals[slot],
                                convert(rest.converter(), token, what, target.label(), path));
            }
            operandCount++;
        }

        requireOptions(spec, options, path);
        for (int slot = 0; slot < spec.positionals().size(); slot++) {
            final boolean missing = switch (spec.positionals().get(slot)) {
                case PositionalSpec.Single<?> single -> single.required() && positionals[slot] == null;
                case PositionalSpec.Rest<?> rest -> rest.required() && positionals[slot] == null;
            };
            if (missing) {
                throw new CommandException("missing required argument <" + spec.positionals().get(slot).label()
                        + "> for '" + text(path) + "'", path);
            }
        }
        if (spec.handler().isEmpty()) {
            throw new CommandException("missing subcommand for '" + text(path) + "'", path);
        }
        for (final Object[] slots : optionValues) {
            freeze(slots);
        }
        freeze(positionals);
        return new ParsedArgs(path, optionValues, positionals);
    }

    /**
     * Returns the index of the option of a command that has the given name.
     *
     * <p>The parser needs the index, not the option, because values are stored in slots parallel
     * to the command's options.</p>
     *
     * @param spec the command; must not be {@code null}
     * @param name the option name as typed; must not be {@code null}
     * @return the index in {@code spec.options()}, or {@code -1} if no option has that name
     */
    @Contract(pure = true)
    private static int optionIndex(@NotNull final CommandSpec spec, @NotNull final String name) {
        for (int index = 0; index < spec.options().size(); index++) {
            if (spec.options().get(index).names().contains(name)) {
                return index;
            }
        }
        return -1;
    }

    /**
     * Rejects a second occurrence of a flag or single-value option.
     *
     * @param slot the current slot content; {@code null} if not given yet
     * @param name the option name as typed; must not be {@code null}
     * @param path the current command path; must not be {@code null}
     * @throws CommandException if {@code slot} is already filled
     */
    private static void requireNotGiven(@Nullable final Object slot, @NotNull final String name,
                                        @NotNull final List<CommandSpec> path) throws CommandException {
        if (slot != null) {
            throw new CommandException("option '" + name + "' given more than once", path);
        }
    }

    /**
     * Checks that every required single-value option of a command was given.
     *
     * @param spec    the command being finished; must not be {@code null}
     * @param options its option slots; must not be {@code null}
     * @param path    the command path ending with {@code spec}; must not be {@code null}
     * @throws CommandException for the first required option, in declaration order, without a value
     */
    private static void requireOptions(@NotNull final CommandSpec spec, @NotNull final Object[] options,
                                       @NotNull final List<CommandSpec> path) throws CommandException {
        for (int slot = 0; slot < options.length; slot++) {
            if (spec.options().get(slot) instanceof OptionSpec.Value<?> value && value.required()
                    && options[slot] == null) {
                throw new CommandException(
                        "missing required option '" + value.name() + "' for '" + text(path) + "'", path);
            }
        }
    }

    /**
     * Runs a converter on one value text.
     *
     * <p>{@link IllegalArgumentException} and {@link DateTimeException} are the converter's ways
     * of rejecting the text and become a {@link CommandException}: the first is the convention of
     * {@code Integer.parseInt}, {@code URI.create}, {@code Path.of} and {@code Enum.valueOf}, the
     * second that of {@code LocalDate.parse}, {@code Duration.parse} and the other parsers of
     * {@code java.time}. Any other exception is not the user's fault and propagates unchanged.</p>
     *
     * @param converter the converter; must not be {@code null}
     * @param text      the text to convert; must not be {@code null}
     * @param what      {@code option '<name>'} or {@code argument <label>}, for the message; must not
     *                  be {@code null}
     * @param name      the option name or label, for the {@code null} result message; must not be
     *                  {@code null}
     * @param path      the current command path; must not be {@code null}
     * @return the converted value; never {@code null}
     * @throws CommandException     if the converter throws {@link IllegalArgumentException} or
     *                              {@link DateTimeException}
     * @throws NullPointerException if the converter returns {@code null}
     */
    @NotNull
    private static Object convert(@NotNull final Function<? super String, ?> converter,
                                  @NotNull final String text, @NotNull final String what,
                                  @NotNull final String name, @NotNull final List<CommandSpec> path)
            throws CommandException {
        final Object converted;
        try {
            converted = converter.apply(text);
        } catch (final IllegalArgumentException | DateTimeException e) {
            final String detail = e.getMessage() == null ? "" : ": " + e.getMessage();
            throw new CommandException("invalid value '" + text + "' for " + what + detail, path, e);
        }
        if (converted == null) {
            throw new NullPointerException("converter returned null for '" + name + "'");
        }
        return converted;
    }

    /**
     * Returns a list slot with one more value.
     *
     * <p>The slot collects into one mutable list for the whole parse, so appending takes constant
     * time; {@link #freeze(Object[])} makes it unmodifiable at the end.</p>
     *
     * @param slot  the current slot content: {@code null} or the gathered earlier values
     * @param value the value to append; must not be {@code null}
     * @return the gathered values with {@code value} last; never {@code null}
     */
    @NotNull
    private static Gathered appended(@Nullable final Object slot, @NotNull final Object value) {
        final Gathered gathered = slot instanceof Gathered earlier ? earlier : new Gathered();
        gathered.values.add(value);
        return gathered;
    }

    /**
     * Replaces every gathered list in an array of slots with an unmodifiable copy of its values.
     *
     * <p>Slots of repeatable options and rest arguments hold unmodifiable lists, which is what
     * {@link ParsedArgs} hands out.</p>
     *
     * @param slots the slots to finish; must not be {@code null}
     */
    private static void freeze(@NotNull final Object[] slots) {
        for (int index = 0; index < slots.length; index++) {
            if (slots[index] instanceof Gathered gathered) {
                slots[index] = List.copyOf(gathered.values);
            }
        }
    }

    /**
     * Returns the names of a command path joined with single spaces.
     *
     * @param path the path; must not be {@code null}
     * @return the text, for example {@code remote add}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static String text(@NotNull final List<CommandSpec> path) {
        return path.stream().map(CommandSpec::name).collect(Collectors.joining(" "));
    }

    /**
     * The values given so far for one repeatable option or rest argument.
     *
     * <p>A type of its own, not a bare list, so that {@link #freeze(Object[])} cannot mistake a
     * converted value that happens to be a list for a slot that is still being collected. Confined
     * to the thread of one parse.</p>
     */
    private static final class Gathered {

        /**
         * The converted values in the order they were given.
         */
        @NotNull
        private final List<Object> values = new ArrayList<>();

        /**
         * Creates an empty list of values.
         */
        private Gathered() {
        }
    }
}
