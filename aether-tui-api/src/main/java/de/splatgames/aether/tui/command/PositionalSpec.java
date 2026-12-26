package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * A positional argument of a command: a value identified by its place among the command's
 * arguments rather than by a name.
 *
 * <p>Arguments come in two kinds:</p>
 * <ul>
 *   <li>{@link Single} - exactly one argument; required by default ({@code <key>}), or optional
 *       with an optional default ({@code [<value>]});</li>
 *   <li>{@link Rest} - all remaining arguments; optional by default ({@code [<file>...]}), or
 *       required to receive at least one ({@code <file>...}).</li>
 * </ul>
 * <p>The interface is sealed, so a {@code switch} over an argument needs no {@code default}.</p>
 *
 * <h2>Order Rules</h2>
 * <p>A command checks the order of its arguments when it is built: a required {@link Single}
 * never follows an optional one, and a {@link Rest} is always the last argument. The parser fills
 * arguments in declaration order, so with {@code k} singles and a trailing rest the first
 * {@code k} operands go to the singles and every further operand to the rest. A command that has
 * arguments cannot have subcommands.</p>
 *
 * <h2>Labels, Converters and Equality</h2>
 * <p>The label names the argument in help ({@code <label>}) and messages. It is non-empty and
 * contains no whitespace, no control character and none of {@code < > [ ]}. Converters follow the
 * same rules as those of options: throw {@link IllegalArgumentException} or
 * {@link java.time.DateTimeException} for rejected text, never return {@code null}. Arguments are
 * records compared by their components, including converter and completer instances; declare each
 * once as a constant and use that instance with
 * {@link ParsedArgs#value(Single)} and {@link ParsedArgs#values(Rest)}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Both records are immutable if their converter, completer and default value are.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * static final PositionalSpec.Single<String> KEY = PositionalSpec.single("key")
 *         .withDescription("the key");
 * static final PositionalSpec.Single<String> VALUE = PositionalSpec.single("value")
 *         .withDescription("the new value")
 *         .withRequired(false);
 *
 * CommandSpec config = Command.named("config")
 *         .positional(KEY)
 *         .positional(VALUE)
 *         .handler(context -> {
 *             String key = context.args().value(KEY).orElseThrow();   // required: always present
 *             Optional<String> value = context.args().value(VALUE);
 *             return Cmd.none();
 *         })
 *         .build();
 * }</pre>
 *
 * @author Erik Pförtner
 * @see CommandSpec
 * @see OptionSpec
 * @see ParsedArgs
 * @since 0.1.0
 */
public sealed interface PositionalSpec permits PositionalSpec.Single, PositionalSpec.Rest {

    /**
     * Returns the label of this argument.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * PositionalSpec.single("key").label();   // "key", shown as <key>
     * }</pre>
     *
     * @return the label; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    String label();

    /**
     * Returns the description shown in help.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * PositionalSpec.single("key").withDescription("the key").description();   // "the key"
     * }</pre>
     *
     * @return the description, possibly empty or spanning several lines; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    String description();

    /**
     * Creates a required single argument whose value is the text as given.
     *
     * <p>Every argument created by this factory shares one converter instance, so two of them with
     * the same label are equal.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * static final PositionalSpec.Single<String> NAME = PositionalSpec.single("name");
     * }</pre>
     *
     * @param label the label; must not be {@code null}
     * @return a new required argument without description, default or completer; never
     *         {@code null}
     * @throws NullPointerException     if {@code label} is {@code null}
     * @throws IllegalArgumentException if {@code label} is not a valid label
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static Single<String> single(@NotNull final String label) {
        return single(label, Names.IDENTITY);
    }

    /**
     * Creates a required single argument whose value is converted to {@code T}.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * static final PositionalSpec.Single<UUID> ID = PositionalSpec.single("id", UUID::fromString);
     * }</pre>
     *
     * @param label     the label; must not be {@code null}
     * @param converter turns the argument text into the value; must not be {@code null}
     * @param <T>       the type of the value
     * @return a new required argument without description, default or completer; never
     *         {@code null}
     * @throws NullPointerException     if {@code label} or {@code converter} is {@code null}
     * @throws IllegalArgumentException if {@code label} is not a valid label
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    static <T> Single<T> single(@NotNull final String label,
                                @NotNull final Function<? super String, ? extends T> converter) {
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(converter, "converter");
        return new Single<>(label, "", converter, true, Optional.empty(), Optional.empty());
    }

    /**
     * Creates an optional argument taking all remaining operands as text.
     *
     * <p>Every argument created by this factory shares one converter instance.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * static final PositionalSpec.Rest<String> WORDS = PositionalSpec.rest("words").withRequired(true);
     * }</pre>
     *
     * @param label the label; must not be {@code null}
     * @return a new optional rest argument without description or completer; never {@code null}
     * @throws NullPointerException     if {@code label} is {@code null}
     * @throws IllegalArgumentException if {@code label} is not a valid label
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static Rest<String> rest(@NotNull final String label) {
        return rest(label, Names.IDENTITY);
    }

    /**
     * Creates an optional argument taking all remaining operands, each converted to {@code T}.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * static final PositionalSpec.Rest<Path> FILES = PositionalSpec.rest("file", Path::of);
     * }</pre>
     *
     * @param label     the label; must not be {@code null}
     * @param converter turns each operand text into a value; must not be {@code null}
     * @param <T>       the type of each value
     * @return a new optional rest argument without description or completer; never {@code null}
     * @throws NullPointerException     if {@code label} or {@code converter} is {@code null}
     * @throws IllegalArgumentException if {@code label} is not a valid label
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    static <T> Rest<T> rest(@NotNull final String label,
                            @NotNull final Function<? super String, ? extends T> converter) {
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(converter, "converter");
        return new Rest<>(label, "", converter, false, Optional.empty());
    }

    /**
     * Exactly one operand.
     *
     * <p>A required single must be given; an optional one may be left out, in which case
     * {@link ParsedArgs#value(Single)} gives its default or nothing.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * static final PositionalSpec.Single<String> BRANCH = PositionalSpec.single("branch")
     *         .withDescription("the branch to check out")
     *         .withDefault("main");
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable if the converter, the completer and the default value are.</p>
     *
     * @param label        the label; must not be {@code null} and must be a valid label
     * @param description  the help description; must not be {@code null}, may be empty
     * @param converter    turns the operand text into the value; must not be {@code null}
     * @param required     whether parsing fails when the operand is missing
     * @param defaultValue the value when the operand is missing; must not be {@code null}; must be
     *                     empty if {@code required}
     * @param completer    completes the operand; must not be {@code null}, may be empty
     * @param <T>          the type of the value
     */
    record Single<T>(@NotNull String label, @NotNull String description,
                     @NotNull Function<? super String, ? extends T> converter, boolean required,
                     @NotNull Optional<T> defaultValue, @NotNull Optional<CompletionProvider> completer)
            implements PositionalSpec {

        /**
         * Validates the components.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * PositionalSpec.Single<String> key = new PositionalSpec.Single<>("key", "the key", Function.identity(),
         *         true, Optional.empty(), Optional.empty());
         * }</pre>
         *
         * @param label        the label; must not be {@code null}
         * @param description  the help description; must not be {@code null}
         * @param converter    turns the operand text into the value; must not be {@code null}
         * @param required     whether the operand must be given
         * @param defaultValue the value when missing; must not be {@code null}
         * @param completer    completes the operand; must not be {@code null}
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if {@code label} is invalid, or {@code required} is
         *                                  combined with a default value
         *                                  ({@code a required argument cannot have a default value: <label>})
         */
        public Single {
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(converter, "converter");
            Objects.requireNonNull(defaultValue, "defaultValue");
            Objects.requireNonNull(completer, "completer");
            Names.requireLabel(label);
            if (required && defaultValue.isPresent()) {
                throw new IllegalArgumentException("a required argument cannot have a default value: <" + label + ">");
            }
        }

        /**
         * Returns a copy with another description.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * PositionalSpec.Single<String> key = PositionalSpec.single("key").withDescription("the key");
         * }</pre>
         *
         * @param description the help description; must not be {@code null}
         * @return a new argument; never {@code null}
         * @throws NullPointerException if {@code description} is {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Single<T> withDescription(@NotNull final String description) {
            return new Single<>(this.label, description, this.converter, this.required, this.defaultValue,
                    this.completer);
        }

        /**
         * Returns a copy that is required or optional.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * PositionalSpec.Single<String> value = PositionalSpec.single("value").withRequired(false);
         * }</pre>
         *
         * @param required whether parsing fails when the operand is missing
         * @return a new argument; never {@code null}
         * @throws IllegalArgumentException if {@code required} is {@code true} and this argument has
         *                                  a default value
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Single<T> withRequired(final boolean required) {
            return new Single<>(this.label, this.description, this.converter, required, this.defaultValue,
                    this.completer);
        }

        /**
         * Returns a copy with a default value, which also makes the argument optional.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * PositionalSpec.Single<String> branch = PositionalSpec.single("branch").withDefault("main");
         * }</pre>
         *
         * @param value the value when the operand is missing; must not be {@code null}
         * @return a new, optional argument; never {@code null}
         * @throws NullPointerException if {@code value} is {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Single<T> withDefault(@NotNull final T value) {
            Objects.requireNonNull(value, "value");
            return new Single<>(this.label, this.description, this.converter, false, Optional.of(value),
                    this.completer);
        }

        /**
         * Returns a copy whose operand is completed by the given provider.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * PositionalSpec.Single<String> color = PositionalSpec.single("name").withCompleter(request ->
         *         Stream.of("red", "green", "blue").filter(c -> c.startsWith(request.word()))
         *                 .map(Candidate::of).toList());
         * }</pre>
         *
         * @param completer the provider asked when the cursor is on this operand; must not be
         *                  {@code null}
         * @return a new argument; never {@code null}
         * @throws NullPointerException if {@code completer} is {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Single<T> withCompleter(@NotNull final CompletionProvider completer) {
            Objects.requireNonNull(completer, "completer");
            return new Single<>(this.label, this.description, this.converter, this.required, this.defaultValue,
                    Optional.of(completer));
        }
    }

    /**
     * All remaining operands.
     *
     * <p>{@code required} means at least one operand. {@link ParsedArgs#values(Rest)} gives the
     * values in command-line order, possibly none.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * static final PositionalSpec.Rest<Path> FILES = PositionalSpec.rest("file", Path::of)
     *         .withDescription("the files to add")
     *         .withRequired(true);
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable if the converter and the completer are.</p>
     *
     * @param label       the label; must not be {@code null} and must be a valid label
     * @param description the help description; must not be {@code null}, may be empty
     * @param converter   turns each operand text into a value; must not be {@code null}
     * @param required    whether parsing fails when no operand is left for this argument
     * @param completer   completes an operand; must not be {@code null}, may be empty
     * @param <T>         the type of each value
     */
    record Rest<T>(@NotNull String label, @NotNull String description,
                   @NotNull Function<? super String, ? extends T> converter, boolean required,
                   @NotNull Optional<CompletionProvider> completer) implements PositionalSpec {

        /**
         * Validates the components.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * PositionalSpec.Rest<String> words = new PositionalSpec.Rest<>("words", "", Function.identity(), true,
         *         Optional.empty());
         * }</pre>
         *
         * @param label       the label; must not be {@code null}
         * @param description the help description; must not be {@code null}
         * @param converter   turns each operand text into a value; must not be {@code null}
         * @param required    whether at least one operand must be given
         * @param completer   completes an operand; must not be {@code null}
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if {@code label} is invalid
         */
        public Rest {
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(converter, "converter");
            Objects.requireNonNull(completer, "completer");
            Names.requireLabel(label);
        }

        /**
         * Returns a copy with another description.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * PositionalSpec.Rest<String> words = PositionalSpec.rest("words").withDescription("the words to print");
         * }</pre>
         *
         * @param description the help description; must not be {@code null}
         * @return a new argument; never {@code null}
         * @throws NullPointerException if {@code description} is {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Rest<T> withDescription(@NotNull final String description) {
            return new Rest<>(this.label, description, this.converter, this.required, this.completer);
        }

        /**
         * Returns a copy that requires at least one operand, or none.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * PositionalSpec.Rest<String> words = PositionalSpec.rest("words").withRequired(true);   // <words>...
         * }</pre>
         *
         * @param required whether parsing fails when no operand is left for this argument
         * @return a new argument; never {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Rest<T> withRequired(final boolean required) {
            return new Rest<>(this.label, this.description, this.converter, required, this.completer);
        }

        /**
         * Returns a copy whose operands are completed by the given provider.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * PositionalSpec.Rest<String> names = PositionalSpec.rest("command").withCompleter(request ->
         *         registry.commands().stream().map(CommandSpec::name)
         *                 .filter(n -> n.startsWith(request.word())).map(Candidate::of).toList());
         * }</pre>
         *
         * @param completer the provider asked when the cursor is on an operand of this argument; must
         *                  not be {@code null}
         * @return a new argument; never {@code null}
         * @throws NullPointerException if {@code completer} is {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public Rest<T> withCompleter(@NotNull final CompletionProvider completer) {
            Objects.requireNonNull(completer, "completer");
            return new Rest<>(this.label, this.description, this.converter, this.required, Optional.of(completer));
        }
    }
}
