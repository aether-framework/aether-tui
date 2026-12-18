package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The fluent builder of a {@link CommandSpec}.
 *
 * <p>A command is described with plain method calls - no annotations, no reflection - and turned
 * into an immutable {@link CommandSpec} with {@link #build()}:</p>
 * <ul>
 *   <li>{@link #named(String)} - start a command with its primary name;</li>
 *   <li>{@link #alias(String)}, {@link #option(OptionSpec)}, {@link #positional(PositionalSpec)},
 *       {@link #subcommand(CommandSpec)} - append, in declaration order;</li>
 *   <li>{@link #description(String)}, {@link #handler(CommandHandler)} - set, replacing an earlier
 *       value;</li>
 *   <li>{@link #build()} - validate and create the spec.</li>
 * </ul>
 *
 * <h2>Validation</h2>
 * <p>The fluent methods reject only {@code null}, immediately. Every other rule - including the
 * validity of the name given to {@link #named(String)} - is checked by {@link #build()} through the
 * {@link CommandSpec} constructor, so {@code Command.named("")} succeeds and its {@code build()}
 * throws {@link IllegalArgumentException}.</p>
 *
 * <h2>Reuse</h2>
 * <p>{@link #build()} takes a snapshot. The builder stays usable afterwards; later calls do not
 * affect specs already built, and building twice without changes gives equal specs.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. A builder is confined to one thread at a time. In an interactive
 * application that thread is the event loop thread; a builder used on {@code main} before the
 * event loop runs is handed over safely because the loop thread is started afterwards. No thread
 * check is made.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * static final OptionSpec.Flag UPPER = OptionSpec.flag("-u").withAliases("--upper")
 *         .withDescription("print in upper case");
 * static final OptionSpec.Value<Integer> TIMES = OptionSpec.value("--times", Integer::parseInt)
 *         .withLabel("n").withDescription("how often to print").withDefault(1);
 * static final PositionalSpec.Rest<String> WORDS = PositionalSpec.rest("words")
 *         .withDescription("the words to print").withRequired(true);
 *
 * CommandSpec echo = Command.named("echo")
 *         .alias("say")
 *         .description("Print words")
 *         .option(UPPER)
 *         .option(TIMES)
 *         .positional(WORDS)
 *         .handler(context -> {
 *             String text = String.join(" ", context.args().values(WORDS));
 *             if (context.args().flag(UPPER)) {
 *                 text = text.toUpperCase(Locale.ROOT);
 *             }
 *             int times = context.args().value(TIMES).orElseThrow();
 *             if (context instanceof CommandContext.ProcessInvocation process) {
 *                 for (int i = 0; i < times; i++) {
 *                     process.out().println(text);
 *                 }
 *             }
 *             return Cmd.none();
 *         })
 *         .build();
 * }</pre>
 *
 * @author Erik Pförtner
 * @see CommandSpec
 * @see CommandRegistry
 * @since 0.1.0
 */
public final class Command {

    /**
     * The primary name, validated only by {@link #build()}.
     */
    @NotNull
    private final String name;

    /**
     * The aliases in the order they were added.
     */
    @NotNull
    private final List<String> aliases = new ArrayList<>();

    /**
     * The description; empty until {@link #description(String)} is called.
     */
    @NotNull
    private String description = "";

    /**
     * The options in the order they were added.
     */
    @NotNull
    private final List<OptionSpec> options = new ArrayList<>();

    /**
     * The positional arguments in the order they were added.
     */
    @NotNull
    private final List<PositionalSpec> positionals = new ArrayList<>();

    /**
     * The subcommands in the order they were added.
     */
    @NotNull
    private final List<CommandSpec> subcommands = new ArrayList<>();

    /**
     * The handler, or {@code null} until {@link #handler(CommandHandler)} is called.
     */
    @Nullable
    private CommandHandler handler;

    /**
     * Creates a builder; reached through {@link #named(String)}.
     *
     * @param name the primary name; must not be {@code null}
     */
    private Command(@NotNull final String name) {
        this.name = name;
    }

    /**
     * Starts a command with the given primary name.
     *
     * <p>The name is checked for validity only by {@link #build()}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * CommandSpec quit = Command.named("quit").handler(context -> Cmd.quit()).build();
     * }</pre>
     *
     * @param name the primary name; must not be {@code null}
     * @return a new builder without aliases, description, options, arguments, subcommands or
     *         handler; never {@code null}
     * @throws NullPointerException if {@code name} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public static Command named(@NotNull final String name) {
        Objects.requireNonNull(name, "name");
        return new Command(name);
    }

    /**
     * Appends an alias.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Command.named("config").alias("cfg").alias("settings");
     * }</pre>
     *
     * @param alias a further name; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if {@code alias} is {@code null}
     */
    @Contract("_ -> this")
    @NotNull
    public Command alias(@NotNull final String alias) {
        this.aliases.add(Objects.requireNonNull(alias, "alias"));
        return this;
    }

    /**
     * Sets the description, replacing an earlier one.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Command.named("config").description("Show or edit configuration");
     * }</pre>
     *
     * @param description the help description; must not be {@code null}, may span several lines
     * @return this builder
     * @throws NullPointerException if {@code description} is {@code null}
     */
    @Contract("_ -> this")
    @NotNull
    public Command description(@NotNull final String description) {
        this.description = Objects.requireNonNull(description, "description");
        return this;
    }

    /**
     * Appends an option.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Command.named("config").option(OptionSpec.flag("-j").withAliases("--json"));
     * }</pre>
     *
     * @param option the option; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if {@code option} is {@code null}
     */
    @Contract("_ -> this")
    @NotNull
    public Command option(@NotNull final OptionSpec option) {
        this.options.add(Objects.requireNonNull(option, "option"));
        return this;
    }

    /**
     * Appends a positional argument.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Command.named("config").positional(PositionalSpec.single("key"));
     * }</pre>
     *
     * @param positional the argument; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if {@code positional} is {@code null}
     */
    @Contract("_ -> this")
    @NotNull
    public Command positional(@NotNull final PositionalSpec positional) {
        this.positionals.add(Objects.requireNonNull(positional, "positional"));
        return this;
    }

    /**
     * Appends a subcommand.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * CommandSpec show = Command.named("show").handler(context -> Cmd.none()).build();
     * CommandSpec color = Command.named("color").subcommand(show).build();
     * }</pre>
     *
     * @param subcommand the subcommand, built before this command; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if {@code subcommand} is {@code null}
     */
    @Contract("_ -> this")
    @NotNull
    public Command subcommand(@NotNull final CommandSpec subcommand) {
        this.subcommands.add(Objects.requireNonNull(subcommand, "subcommand"));
        return this;
    }

    /**
     * Sets the handler, replacing an earlier one.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Command.named("quit").handler(context -> Cmd.quit());
     * }</pre>
     *
     * @param handler the code the command runs; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if {@code handler} is {@code null}
     */
    @Contract("_ -> this")
    @NotNull
    public Command handler(@NotNull final CommandHandler handler) {
        this.handler = Objects.requireNonNull(handler, "handler");
        return this;
    }

    /**
     * Validates the current state and creates the spec.
     *
     * <p>The lists are copied, so the builder can be changed and built again without affecting
     * the returned spec.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Command builder = Command.named("status").handler(context -> Cmd.none());
     * CommandSpec plain = builder.build();
     * CommandSpec aliased = builder.alias("st").build();   // plain still has no alias
     * }</pre>
     *
     * @return a new spec; never {@code null}
     * @throws IllegalArgumentException if the spec is invalid, for example the name is invalid or the
     *                                  command has neither a handler nor subcommands; see
     *                                  {@link CommandSpec}
     */
    @Contract(value = "-> new", pure = true)
    @NotNull
    public CommandSpec build() {
        return new CommandSpec(this.name, this.aliases, this.description, this.options, this.positionals,
                this.subcommands,
                Optional.ofNullable(this.handler));
    }
}
