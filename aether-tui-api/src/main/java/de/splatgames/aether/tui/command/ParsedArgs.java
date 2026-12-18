package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The typed result of parsing a command line: which command was selected and the values of its
 * options and arguments.
 *
 * <p>A {@code ParsedArgs} is produced only by the parser - {@link CommandSpec#parse(List)} and
 * {@link CommandRegistry#parse(String)} - and has no public constructor. Values are looked up with
 * the very spec instances the command declared, which gives each lookup its type without a
 * cast:</p>
 * <ul>
 *   <li>{@link #path()}, {@link #command()}, {@link #handler()} - the selected command;</li>
 *   <li>{@link #flag(OptionSpec.Flag)} - whether a flag was given;</li>
 *   <li>{@link #value(OptionSpec.Value)}, {@link #values(OptionSpec.Repeatable)} - option
 *       values;</li>
 *   <li>{@link #value(PositionalSpec.Single)}, {@link #values(PositionalSpec.Rest)} - argument
 *       values.</li>
 * </ul>
 *
 * <h2>Lookup Rules</h2>
 * <p>An option is looked up along the path from the selected command towards the root: the first
 * command whose options contain an option {@code equals} to the argument owns the value, so an
 * option constant declared on both a group and its subcommand reads the subcommand's value.
 * Arguments are looked up on the selected command only. Asking for a spec no command on the path
 * declared throws {@link IllegalArgumentException}. Because specs compare converter instances, a
 * spec rebuilt with a new method reference is not declared - keep specs in constants.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable if the converted values are.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * static final OptionSpec.Flag UPPER = OptionSpec.flag("-u").withAliases("--upper");
 * static final OptionSpec.Value<Integer> TIMES = OptionSpec.value("--times", Integer::parseInt).withDefault(1);
 * static final PositionalSpec.Rest<String> WORDS = PositionalSpec.rest("words").withRequired(true);
 *
 * ParsedArgs args = ECHO.parse(List.of("--times", "2", "hello", "world"));
 * args.flag(UPPER);                    // false
 * args.value(TIMES);                   // Optional[2]
 * args.values(WORDS);                  // [hello, world]
 * args.command().name();               // "echo"
 * }</pre>
 *
 * @author Erik Pförtner
 * @see CommandSpec#parse(List)
 * @see CommandContext#args()
 * @since 0.1.0
 */
public final class ParsedArgs {

    /**
     * The selected command path, root first; never empty.
     */
    @NotNull
    @Unmodifiable
    private final List<CommandSpec> path;

    /**
     * One slot array per path element, parallel to that command's options.
     *
     * <p>A slot holds {@link Boolean#TRUE} for a given flag, the converted value of a single-value
     * option, an unmodifiable list for a repeatable option, or {@code null} when the option was not
     * given.</p>
     */
    @NotNull
    @Unmodifiable
    private final List<Object[]> optionValues;

    /**
     * The slots of the selected command's arguments, parallel to its positionals.
     *
     * <p>A slot holds the converted value of a single argument, an unmodifiable list for a rest
     * argument, or {@code null} when nothing was given.</p>
     */
    @NotNull
    private final Object[] positionalValues;

    /**
     * Creates a parse result.
     *
     * <p>Package-private: only the parser creates results, and the slot layout is its contract
     * with this class. The arrays are copied.</p>
     *
     * @param path             the command path, root first; must not be {@code null} nor empty
     * @param optionValues     one slot array per path element, each as long as that command's
     *                         options; must not be {@code null}
     * @param positionalValues the slots of the last command's positionals; must not be {@code null}
     * @throws NullPointerException     if an argument or element is {@code null}
     * @throws IllegalArgumentException if the path is empty or a slot array does not match its
     *                                  command
     */
    ParsedArgs(@NotNull final List<CommandSpec> path, @NotNull final List<Object[]> optionValues,
               @NotNull final Object[] positionalValues) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(optionValues, "optionValues");
        Objects.requireNonNull(positionalValues, "positionalValues");
        this.path = List.copyOf(path);
        if (this.path.isEmpty()) {
            throw new IllegalArgumentException("path is empty");
        }
        if (optionValues.size() != this.path.size()) {
            throw new IllegalArgumentException("one option slot array per command expected");
        }
        final List<Object[]> copies = new ArrayList<>(optionValues.size());
        for (int index = 0; index < optionValues.size(); index++) {
            final Object[] slots = Objects.requireNonNull(optionValues.get(index), "optionValues");
            if (slots.length != this.path.get(index).options().size()) {
                throw new IllegalArgumentException("option slots do not match '" + this.path.get(index).name() + "'");
            }
            copies.add(slots.clone());
        }
        if (positionalValues.length != this.path.getLast().positionals().size()) {
            throw new IllegalArgumentException("argument slots do not match '" + this.path.getLast().name() + "'");
        }
        this.optionValues = List.copyOf(copies);
        this.positionalValues = positionalValues.clone();
    }

    /**
     * Returns the selected command path, root first.
     *
     * <p>For {@code remote add origin url} parsed by the registry the path is {@code [remote, add]}.
     * It is the input {@link HelpRenderer#renderCommand(List)} expects.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * HelpText usage = HelpRenderer.standard().renderCommand(context.args().path());
     * }</pre>
     *
     * @return the non-empty, unmodifiable path; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<CommandSpec> path() {
        return this.path;
    }

    /**
     * Returns the selected command: the last element of {@link #path()}.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * String name = context.args().command().name();   // "add" for "remote add ..."
     * }</pre>
     *
     * @return the selected command; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public CommandSpec command() {
        return this.path.getLast();
    }

    /**
     * Returns the handler of the selected command.
     *
     * <p>The parser only produces results whose selected command has a handler - a group without
     * one fails with {@code missing subcommand} - so this method never throws for a result
     * obtained from the public API.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd command = parsed.handler().execute(new CommandContext.ProcessInvocation(parsed, out, err));
     * }</pre>
     *
     * @return the handler; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public CommandHandler handler() {
        return command().handler().orElseThrow();
    }

    /**
     * Returns whether a flag was given.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * boolean json = context.args().flag(JSON);
     * }</pre>
     *
     * @param option a flag declared by a command on the path; must not be {@code null}
     * @return {@code true} if the flag was given
     * @throws NullPointerException     if {@code option} is {@code null}
     * @throws IllegalArgumentException if no command on the path declares {@code option}; the message
     *                                  is {@code option '<primary>' is not declared by '<path>'}
     */
    @Contract(pure = true)
    public boolean flag(@NotNull final OptionSpec.Flag option) {
        Objects.requireNonNull(option, "option");
        return optionSlot(option) != null;
    }

    /**
     * Returns the value of a single-value option, or its default.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * int times = context.args().value(TIMES).orElseThrow();   // the default 1 unless given
     * }</pre>
     *
     * @param option a single-value option declared by a command on the path; must not be
     *               {@code null}
     * @param <T>    the type of the value
     * @return the given value, else the option's default, else empty; never {@code null}
     * @throws NullPointerException     if {@code option} is {@code null}
     * @throws IllegalArgumentException if no command on the path declares {@code option}
     */
    @Contract(pure = true)
    @NotNull
    public <T> Optional<T> value(@NotNull final OptionSpec.Value<T> option) {
        Objects.requireNonNull(option, "option");
        final T given = cast(optionSlot(option));
        return given != null ? Optional.of(given) : option.defaultValue();
    }

    /**
     * Returns the values of a repeatable option in command-line order.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * for (String tag : context.args().values(TAG)) {
     *     tags.add(tag);
     * }
     * }</pre>
     *
     * @param option a repeatable option declared by a command on the path; must not be {@code null}
     * @param <T>    the type of each value
     * @return the unmodifiable values, empty if the option was not given; never {@code null}
     * @throws NullPointerException     if {@code option} is {@code null}
     * @throws IllegalArgumentException if no command on the path declares {@code option}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public <T> List<T> values(@NotNull final OptionSpec.Repeatable<T> option) {
        Objects.requireNonNull(option, "option");
        final List<T> given = cast(optionSlot(option));
        return given != null ? given : List.of();
    }

    /**
     * Returns the value of a single argument, or its default.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * String key = context.args().value(KEY).orElseThrow();   // KEY is required
     * }</pre>
     *
     * @param argument a single argument declared by the selected command; must not be {@code null}
     * @param <T>      the type of the value
     * @return the given value, else the argument's default, else empty; never {@code null}
     * @throws NullPointerException     if {@code argument} is {@code null}
     * @throws IllegalArgumentException if the selected command does not declare {@code argument}; the
     *                                  message is {@code argument <label> is not declared by '<path>'}
     */
    @Contract(pure = true)
    @NotNull
    public <T> Optional<T> value(@NotNull final PositionalSpec.Single<T> argument) {
        Objects.requireNonNull(argument, "argument");
        final T given = cast(positionalSlot(argument));
        return given != null ? Optional.of(given) : argument.defaultValue();
    }

    /**
     * Returns the values of a rest argument in command-line order.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * String text = String.join(" ", context.args().values(WORDS));
     * }</pre>
     *
     * @param argument a rest argument declared by the selected command; must not be {@code null}
     * @param <T>      the type of each value
     * @return the unmodifiable values, possibly empty; never {@code null}
     * @throws NullPointerException     if {@code argument} is {@code null}
     * @throws IllegalArgumentException if the selected command does not declare {@code argument}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public <T> List<T> values(@NotNull final PositionalSpec.Rest<T> argument) {
        Objects.requireNonNull(argument, "argument");
        final List<T> given = cast(positionalSlot(argument));
        return given != null ? given : List.of();
    }

    /**
     * Returns the slot of an option, searching the path from the selected command to the root.
     *
     * @param option the option; must not be {@code null}
     * @return the slot content, {@code null} if the option was not given
     * @throws IllegalArgumentException if no command on the path declares {@code option}
     */
    @Contract(pure = true)
    @Nullable
    private Object optionSlot(@NotNull final OptionSpec option) {
        for (int level = this.path.size() - 1; level >= 0; level--) {
            final int index = this.path.get(level).options().indexOf(option);
            if (index >= 0) {
                return this.optionValues.get(level)[index];
            }
        }
        throw new IllegalArgumentException("option '" + option.name() + "' is not declared by '" + pathText() + "'");
    }

    /**
     * Returns the slot of an argument of the selected command.
     *
     * @param argument the argument; must not be {@code null}
     * @return the slot content, {@code null} if nothing was given
     * @throws IllegalArgumentException if the selected command does not declare {@code argument}
     */
    @Contract(pure = true)
    @Nullable
    private Object positionalSlot(@NotNull final PositionalSpec argument) {
        final int index = command().positionals().indexOf(argument);
        if (index < 0) {
            throw new IllegalArgumentException(
                    "argument <" + argument.label() + "> is not declared by '" + pathText() + "'");
        }
        return this.positionalValues[index];
    }

    /**
     * Returns the names of the path joined with single spaces, for messages.
     *
     * @return the path text, for example {@code remote add}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private String pathText() {
        return this.path.stream().map(CommandSpec::name).collect(Collectors.joining(" "));
    }

    /**
     * Casts a slot to the type its spec declares.
     *
     * <p>The cast cannot fail: a slot found through a spec was filled by that very spec's converter
     * (or, for list slots, with a list of its results), and specs are found by {@code equals},
     * which includes the converter instance.</p>
     *
     * @param slot the slot content; may be {@code null}
     * @param <T>  the declared type
     * @return {@code slot}, typed
     */
    @SuppressWarnings({"unchecked", "TypeParameterUnusedInFormals"})
    @Contract(value = "_ -> param1", pure = true)
    @Nullable
    private static <T> T cast(@Nullable final Object slot) {
        return (T) slot;
    }
}
