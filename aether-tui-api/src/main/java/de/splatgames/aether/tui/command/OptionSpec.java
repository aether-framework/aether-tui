package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * An option of a command: a named switch or a named value, written before, between or after the
 * command's arguments.
 *
 * <p>Options come in three kinds, one record each:</p>
 * <ul>
 *   <li>{@link Flag} - present or absent, takes no value ({@code --json});</li>
 *   <li>{@link Value} - takes one value, given at most once ({@code --scope user} or
 *       {@code --scope=user}); optionally required or with a default;</li>
 *   <li>{@link Repeatable} - takes one value per occurrence and may be given any number of times
 *       ({@code --tag a --tag b}).</li>
 * </ul>
 * <p>The interface is sealed, so a {@code switch} over an option needs no {@code default}.</p>
 *
 * <h2>Names</h2>
 * <p>Every option has one or more names; the first is its primary name, used in messages and
 * help. A short name is {@code -} followed by one ASCII letter or digit ({@code -j}, {@code -9});
 * a long name is {@code --} followed by an ASCII letter or digit and then ASCII letters, digits,
 * {@code -}, {@code _} or {@code .} ({@code --dry-run}, {@code --log.level}). Names are matched
 * exactly: there is no clustering of short options ({@code -ab}), no value attached to a short
 * name ({@code -ofile}) and no abbreviation of long names. A value may be attached to a long name
 * with {@code =}.</p>
 *
 * <h2>Converters</h2>
 * <p>A {@link Value} or {@link Repeatable} turns the text of each value into its type with a
 * converter. A converter throws {@link IllegalArgumentException} or
 * {@link java.time.DateTimeException} for text it rejects - the parser turns that into a
 * {@link CommandException} naming the option, so {@code Integer::parseInt}, {@code Path::of},
 * {@code LocalDate::parse} and {@code Duration::parse} can be used as they are. Any other exception
 * propagates unchanged, so a converter that uses an API with a different exception wraps it. A
 * converter also wraps an exception to give the user a better message:</p>
 * <pre>{@code
 * OptionSpec.Value<Duration> timeout = OptionSpec.value("--timeout", text -> {
 *     try {
 *         return Duration.parse(text);
 *     } catch (DateTimeParseException e) {
 *         throw new IllegalArgumentException("expected a duration such as PT30S", e);
 *     }
 * });
 * }</pre>
 * <p>A converter must not return {@code null}; the parser reports that as a
 * {@link NullPointerException}.</p>
 *
 * <h2>Equality and Lookup</h2>
 * <p>Options are records and compare by their components, including the converter and completer
 * <em>instances</em>. Two method references written separately are never equal, even to the same
 * method, so an option rebuilt from scratch does not equal the one the command declared. Declare
 * each option once, typically as a {@code static final} constant, and use that very instance both
 * when building the command and when reading the parsed value with
 * {@link ParsedArgs#value(Value)}:</p>
 * <pre>{@code
 * static final OptionSpec.Value<Integer> COUNT = OptionSpec.value("--count", Integer::parseInt);
 *
 * // COUNT.equals(OptionSpec.value("--count", Integer::parseInt)) is false:
 * // the second Integer::parseInt is a different function instance.
 * }</pre>
 *
 * <h2>Thread Safety</h2>
 * <p>All three records are immutable if their converter, completer and default value are.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * static final OptionSpec.Flag JSON = OptionSpec.flag("-j")
 *         .withAliases("--json")
 *         .withDescription("machine-readable output");
 * static final OptionSpec.Value<String> SCOPE = OptionSpec.value("--scope")
 *         .withDescription("where to write")
 *         .withDefault("user")
 *         .withCompleter(request -> Stream.of("user", "project")
 *                 .filter(scope -> scope.startsWith(request.word()))
 *                 .map(Candidate::of)
 *                 .toList());
 * static final OptionSpec.Repeatable<String> TAG = OptionSpec.repeatable("--tag")
 *         .withDescription("a tag to add");
 *
 * CommandSpec config = Command.named("config")
 *         .option(JSON).option(SCOPE).option(TAG)
 *         .handler(context -> {
 *             ParsedArgs args = context.args();
 *             boolean json = args.flag(JSON);
 *             String scope = args.value(SCOPE).orElseThrow();   // "user" unless given
 *             List<String> tags = args.values(TAG);
 *             return Cmd.none();
 *         })
 *         .build();
 * }</pre>
 *
 * @author Erik Pförtner
 * @see CommandSpec
 * @see PositionalSpec
 * @see ParsedArgs
 * @since 0.1.0
 */
public sealed interface OptionSpec permits OptionSpec.Flag, OptionSpec.Value, OptionSpec.Repeatable {

    /**
     * Returns the names of this option, primary name first.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * OptionSpec.flag("-j").withAliases("--json").names();   // [-j, --json]
     * }</pre>
     *
     * @return the non-empty, unmodifiable list of distinct names; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    List<String> names();

    /**
     * Returns the description shown in help.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * OptionSpec.flag("--json").withDescription("machine-readable output").description();
     * }</pre>
     *
     * @return the description, possibly empty or spanning several lines; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    String description();

    /**
     * Returns the primary name of this option: the first of {@link #names()}.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * OptionSpec.flag("-j").withAliases("--json").name();   // "-j"
     * }</pre>
     *
     * @return the primary name; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    default String name() {
        return names().getFirst();
    }

    /**
     * Creates a flag with one name and no description.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * static final OptionSpec.Flag VERBOSE = OptionSpec.flag("-v").withAliases("--verbose");
     * }</pre>
     *
     * @param name the primary name, for example {@code --json}; must not be {@code null}
     * @return a new flag; never {@code null}
     * @throws NullPointerException     if {@code name} is {@code null}
     * @throws IllegalArgumentException if {@code name} is not a valid option name
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static Flag flag(@NotNull final String name) {
        Objects.requireNonNull(name, "name");
        return new Flag(List.of(name), "");
    }

    /**
     * Creates a single-value option whose value is the text as given.
     *
     * <p>The option is optional, has no default and no completer; its label is the name without
     * leading dashes. Every option created by this factory shares one converter instance, so two
     * of them with the same name are equal.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * static final OptionSpec.Value<String> SCOPE = OptionSpec.value("--scope").withDefault("user");
     * }</pre>
     *
     * @param name the primary name; must not be {@code null}
     * @return a new option of type {@code String}; never {@code null}
     * @throws NullPointerException     if {@code name} is {@code null}
     * @throws IllegalArgumentException if {@code name} is not a valid option name
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static Value<String> value(@NotNull final String name) {
        return value(name, Names.IDENTITY);
    }

    /**
     * Creates a single-value option whose value is converted to {@code T}.
     *
     * <p>The option is optional, has no default and no completer; its label is the name without
     * leading dashes. The converter throws {@link IllegalArgumentException} or
     * {@link java.time.DateTimeException} for text it rejects and wraps any other exception; see
     * the interface documentation.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * static final OptionSpec.Value<Integer> TIMES = OptionSpec.value("--times", Integer::parseInt)
     *         .withLabel("n")
     *         .withDefault(1);
     * }</pre>
     *
     * @param name      the primary name; must not be {@code null}
     * @param converter turns the value text into the value; must not be {@code null}
     * @param <T>       the type of the value
     * @return a new option; never {@code null}
     * @throws NullPointerException     if {@code name} or {@code converter} is {@code null}
     * @throws IllegalArgumentException if {@code name} is not a valid option name
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    static <T> Value<T> value(@NotNull final String name,
                              @NotNull final Function<? super String, ? extends T> converter) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(converter, "converter");
        return new Value<>(List.of(name), "", Names.defaultLabel(name), converter, false, Optional.empty(),
                Optional.empty());
    }

    /**
     * Creates a repeatable option whose values are the texts as given.
     *
     * <p>The option has no completer; its label is the name without leading dashes. Every option
     * created by this factory shares one converter instance.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * static final OptionSpec.Repeatable<String> TAG = OptionSpec.repeatable("--tag");
     * }</pre>
     *
     * @param name the primary name; must not be {@code null}
     * @return a new option of type {@code String}; never {@code null}
     * @throws NullPointerException     if {@code name} is {@code null}
     * @throws IllegalArgumentException if {@code name} is not a valid option name
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static Repeatable<String> repeatable(@NotNull final String name) {
        return repeatable(name, Names.IDENTITY);
    }

    /**
     * Creates a repeatable option whose values are converted to {@code T}.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * static final OptionSpec.Repeatable<Path> INCLUDE = OptionSpec.repeatable("-I", Path::of)
     *         .withAliases("--include")
     *         .withLabel("dir");
     * }</pre>
     *
     * @param name      the primary name; must not be {@code null}
     * @param converter turns each value text into a value; must not be {@code null}
     * @param <T>       the type of each value
     * @return a new option; never {@code null}
     * @throws NullPointerException     if {@code name} or {@code converter} is {@code null}
     * @throws IllegalArgumentException if {@code name} is not a valid option name
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    static <T> Repeatable<T> repeatable(@NotNull final String name,
                                        @NotNull final Function<? super String, ? extends T> converter) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(converter, "converter");
        return new Repeatable<>(List.of(name), "", Names.defaultLabel(name), converter, Optional.empty());
    }

    /**
     * Copies and checks a list of option names.
     *
     * <p>Shared by the three records so that they reject the same lists with the same
     * messages.</p>
     *
     * @param names the names; must not be {@code null}
     * @return an unmodifiable copy of {@code names}; never {@code null}
     * @throws NullPointerException     if {@code names} or an element is {@code null}
     * @throws IllegalArgumentException if {@code names} is empty, a name is invalid, or a name
     *                                  occurs twice
     */
    @NotNull
    @Unmodifiable
    private static List<String> checkNames(@NotNull final List<String> names) {
        Objects.requireNonNull(names, "names");
        final List<String> copy = List.copyOf(names);
        if (copy.isEmpty()) {
            throw new IllegalArgumentException("an option needs at least one name");
        }
        final Set<String> seen = new HashSet<>();
        for (final String name : copy) {
            Names.requireOptionName(name);
            if (!seen.add(name)) {
                throw new IllegalArgumentException("duplicate option name: '" + name + "'");
            }
        }
        return copy;
    }

    /**
     * Returns a primary name followed by aliases, for the {@code withAliases} methods.
     *
     * @param primary the primary name; must not be {@code null}
     * @param aliases the aliases; must not be {@code null} nor contain {@code null}
     * @return a new list of {@code primary} and then {@code aliases}; never {@code null}
     * @throws NullPointerException if {@code aliases} or an element is {@code null}
     */
    @NotNull
    private static List<String> withPrimary(@NotNull final String primary,
                                                    @NotNull final String[] aliases) {
        Objects.requireNonNull(aliases, "aliases");
        final List<String> names = new ArrayList<>(aliases.length + 1);
        names.add(primary);
        for (final String alias : aliases) {
            names.add(Objects.requireNonNull(alias, "aliases"));
        }
        return names;
    }

    /**
     * An option that is present or absent and takes no value.
     *
     * <p>Giving a flag twice, or giving it a value with {@code --flag=value}, is a parse error. Read
     * it with {@link ParsedArgs#flag(Flag)}.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * static final OptionSpec.Flag JSON = OptionSpec.flag("-j").withAliases("--json")
     *         .withDescription("machine-readable output");
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @param names       the names, primary name first; must not be {@code null}, non-empty, each a
     *                    valid option name, no duplicates
     * @param description the help description; must not be {@code null}, may be empty
     */
    record Flag(@NotNull @Unmodifiable List<String> names, @NotNull String description) implements OptionSpec {

        /**
         * Validates and copies the components.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.Flag json = new OptionSpec.Flag(List.of("-j", "--json"), "machine-readable output");
         * }</pre>
         *
         * @param names       the names, primary name first; must not be {@code null}
         * @param description the help description; must not be {@code null}
         * @throws NullPointerException     if a component or a name is {@code null}
         * @throws IllegalArgumentException if {@code names} is empty ({@code an option needs at least
         *                                  one name}), a name is invalid, or a name occurs twice
         *                                  ({@code duplicate option name: '<n>'})
         */
        public Flag {
            Objects.requireNonNull(names, "names");
            Objects.requireNonNull(description, "description");
            names = checkNames(names);
        }

        /**
         * Returns a copy whose names are the primary name followed by the given aliases.
         *
         * <p>Earlier aliases are replaced, not extended; no aliases removes them.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.Flag json = OptionSpec.flag("-j").withAliases("--json");   // [-j, --json]
         * json.withAliases();                                                 // [-j]
         * }</pre>
         *
         * @param aliases the aliases in order; must not be {@code null} nor contain {@code null}
         * @return a new flag; never {@code null}
         * @throws NullPointerException     if {@code aliases} or an element is {@code null}
         * @throws IllegalArgumentException if an alias is invalid or repeats a name
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Flag withAliases(@NotNull final String... aliases) {
            return new Flag(withPrimary(name(), aliases), this.description);
        }

        /**
         * Returns a copy with another description.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.Flag quiet = OptionSpec.flag("-q").withDescription("print nothing");
         * }</pre>
         *
         * @param description the help description; must not be {@code null}
         * @return a new flag; never {@code null}
         * @throws NullPointerException if {@code description} is {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Flag withDescription(@NotNull final String description) {
            return new Flag(this.names, description);
        }
    }

    /**
     * An option that takes one value and may be given at most once.
     *
     * <p>The value follows as the next argument ({@code --scope user}) or, for a long name, after
     * {@code =} ({@code --scope=user}, where {@code --scope=} gives the empty text). The next
     * argument is taken as the value even if it looks like an option, so {@code --scope --json}
     * sets the scope to {@code "--json"}. Read it with {@link ParsedArgs#value(Value)}, which
     * falls back to {@link #defaultValue()}.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * static final OptionSpec.Value<Integer> PORT = OptionSpec.value("-p", Integer::parseInt)
     *         .withAliases("--port")
     *         .withDescription("the port to listen on")
     *         .withRequired(true);
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable if the converter, the completer and the default value are.</p>
     *
     * @param names        the names, primary name first; must not be {@code null}, non-empty, each a
     *                     valid option name, no duplicates
     * @param description  the help description; must not be {@code null}, may be empty
     * @param label        the placeholder of the value in help, shown as {@code <label>}; must not be
     *                     {@code null} and must be a valid label
     * @param converter    turns the value text into the value; must not be {@code null}
     * @param required     whether parsing fails when the option is absent
     * @param defaultValue the value when the option is absent; must not be {@code null}; must be
     *                     empty if {@code required}
     * @param completer    completes the value; must not be {@code null}, may be empty
     * @param <T>          the type of the value
     */
    record Value<T>(@NotNull @Unmodifiable List<String> names, @NotNull String description, @NotNull String label,
                    @NotNull Function<? super String, ? extends T> converter, boolean required,
                    @NotNull Optional<T> defaultValue, @NotNull Optional<CompletionProvider> completer)
            implements OptionSpec {

        /**
         * Validates and copies the components.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.Value<String> scope = new OptionSpec.Value<>(List.of("--scope"), "where to write",
         *         "scope", Function.identity(), false, Optional.of("user"), Optional.empty());
         * }</pre>
         *
         * @param names        the names, primary name first; must not be {@code null}
         * @param description  the help description; must not be {@code null}
         * @param label        the value placeholder; must not be {@code null}
         * @param converter    turns the value text into the value; must not be {@code null}
         * @param required     whether the option must be given
         * @param defaultValue the value when absent; must not be {@code null}
         * @param completer    completes the value; must not be {@code null}
         * @throws NullPointerException     if a component or a name is {@code null}
         * @throws IllegalArgumentException if {@code names} is empty, a name is invalid or repeated,
         *                                  {@code label} is invalid, or {@code required} is combined
         *                                  with a default value
         *                                  ({@code a required option cannot have a default value: '<name>'})
         */
        public Value {
            Objects.requireNonNull(names, "names");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(converter, "converter");
            Objects.requireNonNull(defaultValue, "defaultValue");
            Objects.requireNonNull(completer, "completer");
            names = checkNames(names);
            Names.requireLabel(label);
            if (required && defaultValue.isPresent()) {
                throw new IllegalArgumentException(
                        "a required option cannot have a default value: '" + names.getFirst() + "'");
            }
        }

        /**
         * Returns a copy whose names are the primary name followed by the given aliases.
         *
         * <p>Earlier aliases are replaced; no aliases removes them. The label is kept.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.Value<String> output = OptionSpec.value("-o").withAliases("--output");
         * }</pre>
         *
         * @param aliases the aliases in order; must not be {@code null} nor contain {@code null}
         * @return a new option; never {@code null}
         * @throws NullPointerException     if {@code aliases} or an element is {@code null}
         * @throws IllegalArgumentException if an alias is invalid or repeats a name
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Value<T> withAliases(@NotNull final String... aliases) {
            return new Value<>(withPrimary(name(), aliases), this.description, this.label, this.converter,
                    this.required, this.defaultValue,
                    this.completer);
        }

        /**
         * Returns a copy with another description.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.Value<String> scope = OptionSpec.value("--scope").withDescription("where to write");
         * }</pre>
         *
         * @param description the help description; must not be {@code null}
         * @return a new option; never {@code null}
         * @throws NullPointerException if {@code description} is {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Value<T> withDescription(@NotNull final String description) {
            return new Value<>(this.names, description, this.label, this.converter, this.required, this.defaultValue,
                    this.completer);
        }

        /**
         * Returns a copy with another value label.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.value("--times", Integer::parseInt).withLabel("n");   // help: --times <n>
         * }</pre>
         *
         * @param label the placeholder shown in help; must not be {@code null}
         * @return a new option; never {@code null}
         * @throws NullPointerException     if {@code label} is {@code null}
         * @throws IllegalArgumentException if {@code label} is not a valid label
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Value<T> withLabel(@NotNull final String label) {
            return new Value<>(this.names, this.description, label, this.converter, this.required, this.defaultValue,
                    this.completer);
        }

        /**
         * Returns a copy that is required or optional.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.Value<String> user = OptionSpec.value("--user").withRequired(true);
         * }</pre>
         *
         * @param required whether parsing fails when the option is absent
         * @return a new option; never {@code null}
         * @throws IllegalArgumentException if {@code required} is {@code true} and this option has a
         *                                  default value
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Value<T> withRequired(final boolean required) {
            return new Value<>(this.names, this.description, this.label, this.converter, required, this.defaultValue,
                    this.completer);
        }

        /**
         * Returns a copy with a default value, which also makes the option optional.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.Value<Integer> times = OptionSpec.value("--times", Integer::parseInt).withDefault(1);
         * }</pre>
         *
         * @param value the value when the option is absent; must not be {@code null}
         * @return a new, optional option; never {@code null}
         * @throws NullPointerException if {@code value} is {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Value<T> withDefault(@NotNull final T value) {
            Objects.requireNonNull(value, "value");
            return new Value<>(this.names, this.description, this.label, this.converter, false, Optional.of(value),
                    this.completer);
        }

        /**
         * Returns a copy whose value is completed by the given provider.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.Value<String> scope = OptionSpec.value("--scope").withCompleter(request ->
         *         Stream.of("user", "project").filter(s -> s.startsWith(request.word())).map(Candidate::of).toList());
         * }</pre>
         *
         * @param completer the provider asked when the cursor is on this option's value; must not be
         *                  {@code null}
         * @return a new option; never {@code null}
         * @throws NullPointerException if {@code completer} is {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Value<T> withCompleter(@NotNull final CompletionProvider completer) {
            Objects.requireNonNull(completer, "completer");
            return new Value<>(this.names, this.description, this.label, this.converter, this.required,
                    this.defaultValue,
                    Optional.of(completer));
        }
    }

    /**
     * An option that takes one value per occurrence and may be given any number of times.
     *
     * <p>Values are collected in command-line order. Read them with
     * {@link ParsedArgs#values(Repeatable)}, which gives an empty list when the option is
     * absent.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * static final OptionSpec.Repeatable<String> TAG = OptionSpec.repeatable("--tag")
     *         .withDescription("a tag to add");
     * // "--tag a --tag=b" -> [a, b]
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable if the converter and the completer are.</p>
     *
     * @param names       the names, primary name first; must not be {@code null}, non-empty, each a
     *                    valid option name, no duplicates
     * @param description the help description; must not be {@code null}, may be empty
     * @param label       the placeholder of a value in help; must not be {@code null} and must be a
     *                    valid label
     * @param converter   turns each value text into a value; must not be {@code null}
     * @param completer   completes a value; must not be {@code null}, may be empty
     * @param <T>         the type of each value
     */
    record Repeatable<T>(@NotNull @Unmodifiable List<String> names, @NotNull String description,
                         @NotNull String label, @NotNull Function<? super String, ? extends T> converter,
                         @NotNull Optional<CompletionProvider> completer) implements OptionSpec {

        /**
         * Validates and copies the components.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.Repeatable<String> tag = new OptionSpec.Repeatable<>(List.of("--tag"), "a tag", "tag",
         *         Function.identity(), Optional.empty());
         * }</pre>
         *
         * @param names       the names, primary name first; must not be {@code null}
         * @param description the help description; must not be {@code null}
         * @param label       the value placeholder; must not be {@code null}
         * @param converter   turns each value text into a value; must not be {@code null}
         * @param completer   completes a value; must not be {@code null}
         * @throws NullPointerException     if a component or a name is {@code null}
         * @throws IllegalArgumentException if {@code names} is empty, a name is invalid or repeated, or
         *                                  {@code label} is invalid
         */
        public Repeatable {
            Objects.requireNonNull(names, "names");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(converter, "converter");
            Objects.requireNonNull(completer, "completer");
            names = checkNames(names);
            Names.requireLabel(label);
        }

        /**
         * Returns a copy whose names are the primary name followed by the given aliases.
         *
         * <p>Earlier aliases are replaced; no aliases removes them. The label is kept.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.Repeatable<String> tag = OptionSpec.repeatable("-t").withAliases("--tag");
         * }</pre>
         *
         * @param aliases the aliases in order; must not be {@code null} nor contain {@code null}
         * @return a new option; never {@code null}
         * @throws NullPointerException     if {@code aliases} or an element is {@code null}
         * @throws IllegalArgumentException if an alias is invalid or repeats a name
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Repeatable<T> withAliases(@NotNull final String... aliases) {
            return new Repeatable<>(withPrimary(name(), aliases), this.description, this.label, this.converter,
                    this.completer);
        }

        /**
         * Returns a copy with another description.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.Repeatable<String> tag = OptionSpec.repeatable("--tag").withDescription("a tag to add");
         * }</pre>
         *
         * @param description the help description; must not be {@code null}
         * @return a new option; never {@code null}
         * @throws NullPointerException if {@code description} is {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Repeatable<T> withDescription(@NotNull final String description) {
            return new Repeatable<>(this.names, description, this.label, this.converter, this.completer);
        }

        /**
         * Returns a copy with another value label.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.repeatable("-I", Path::of).withLabel("dir");   // help: -I <dir>
         * }</pre>
         *
         * @param label the placeholder shown in help; must not be {@code null}
         * @return a new option; never {@code null}
         * @throws NullPointerException     if {@code label} is {@code null}
         * @throws IllegalArgumentException if {@code label} is not a valid label
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Repeatable<T> withLabel(@NotNull final String label) {
            return new Repeatable<>(this.names, this.description, label, this.converter, this.completer);
        }

        /**
         * Returns a copy whose values are completed by the given provider.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * OptionSpec.Repeatable<String> tag = OptionSpec.repeatable("--tag").withCompleter(request ->
         *         knownTags.stream().filter(t -> t.startsWith(request.word())).map(Candidate::of).toList());
         * }</pre>
         *
         * @param completer the provider asked when the cursor is on a value of this option; must not
         *                  be {@code null}
         * @return a new option; never {@code null}
         * @throws NullPointerException if {@code completer} is {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Repeatable<T> withCompleter(@NotNull final CompletionProvider completer) {
            Objects.requireNonNull(completer, "completer");
            return new Repeatable<>(this.names, this.description, this.label, this.converter, Optional.of(completer));
        }
    }
}
