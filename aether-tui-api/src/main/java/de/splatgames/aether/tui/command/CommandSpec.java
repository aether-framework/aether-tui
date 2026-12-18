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

/**
 * The immutable description of one command: its names, options, arguments, subcommands and
 * handler.
 *
 * <p>A spec is the single model behind every frontend of the command layer. The same spec parses
 * process arguments ({@link #parse(List)}, {@link CommandRegistry#execute(List,
 * java.io.PrintStream, java.io.PrintStream)}), parses a line typed into a running session
 * ({@link CommandRegistry#execute(String, de.splatgames.aether.tui.view.ViewStack)}), drives live
 * completion ({@link CommandRegistry#complete(CompletionRequest)}) and renders help
 * ({@link HelpRenderer}). It is built with plain method calls - usually through {@link Command} -
 * and involves no annotations and no reflection.</p>
 *
 * <h2>Shape</h2>
 * <ul>
 *   <li>{@link #name()} and {@link #aliases()} - matched exactly and case-sensitively;</li>
 *   <li>{@link #options()} - {@link OptionSpec}s, whose names are unique within the command;</li>
 *   <li>{@link #positionals()} - {@link PositionalSpec}s in order; a required single never follows
 *       an optional argument and a rest argument is always last;</li>
 *   <li>{@link #subcommands()} - child specs, making this command a group such as {@code remote}
 *       with {@code add} and {@code remove}; a command has arguments or subcommands, never
 *       both;</li>
 *   <li>{@link #handler()} - the code to run; a command without subcommands must have one, a
 *       group may have one to run when no subcommand is given.</li>
 * </ul>
 * <p>A spec has no reference to its parent: specs are built bottom-up, so a subcommand is created
 * before the group that contains it. Where the position in the tree matters - help for
 * {@code remote add}, messages naming the path - the path from the root is passed along, as
 * {@link ParsedArgs#path()} does.</p>
 *
 * <h2>Command Line Syntax</h2>
 * <ul>
 *   <li>Options may appear before, between and after operands; the options of a group are accepted
 *       only before its subcommand name.</li>
 *   <li>{@code --name=value} attaches a value to a long option; otherwise a value option takes the
 *       next argument, whatever it looks like.</li>
 *   <li>{@code --} ends the options: everything after it is an operand. A lone {@code -} is always
 *       an operand.</li>
 *   <li>A single-value option or a flag given twice is an error; a repeatable option collects
 *       every occurrence.</li>
 * </ul>
 *
 * <h2>Validation</h2>
 * <p>The constructor rejects an inconsistent spec with {@link IllegalArgumentException}; the checks
 * run in this order and the first failure wins: component nullness, names and aliases, option name
 * uniqueness, argument labels and order, arguments together with subcommands, subcommand name
 * uniqueness, and finally a missing handler.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable if its handler, converters, completers and default values are; then it may be shared
 * between threads freely.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * static final OptionSpec.Flag VERBOSE = OptionSpec.flag("-v").withAliases("--verbose");
 * static final PositionalSpec.Single<String> NAME = PositionalSpec.single("name");
 * static final PositionalSpec.Single<URI> URL = PositionalSpec.single("url", URI::create);
 *
 * CommandSpec add = Command.named("add")
 *         .description("Add a remote")
 *         .positional(NAME).positional(URL)
 *         .handler(context -> {
 *             remotes.put(context.args().value(NAME).orElseThrow(), context.args().value(URL).orElseThrow());
 *             return Cmd.none();
 *         })
 *         .build();
 *
 * CommandSpec remote = Command.named("remote")
 *         .description("Manage remotes")
 *         .option(VERBOSE)
 *         .subcommand(add)
 *         .build();
 *
 * // main(String[] args) of an application whose root command is "remote":
 * ParsedArgs parsed = remote.parse(List.of("--verbose", "add", "origin", "https://example.org/repo"));
 * boolean verbose = parsed.flag(VERBOSE);                     // true, owned by "remote"
 * parsed.path().stream().map(CommandSpec::name).toList();     // [remote, add]
 * }</pre>
 *
 * @param name        the primary name; must not be {@code null} and must be a valid command name
 * @param aliases     further names; must not be {@code null} nor contain {@code null}; each valid and
 *                    distinct from the name and each other
 * @param description the help description; must not be {@code null}, may be empty or span several
 *                    lines
 * @param options     the options in declaration order; must not be {@code null} nor contain
 *                    {@code null}
 * @param positionals the positional arguments in order; must not be {@code null} nor contain
 *                    {@code null}
 * @param subcommands the subcommands in order; must not be {@code null} nor contain {@code null}
 * @param handler     the code to run; must not be {@code null}; may be empty only if
 *                    {@code subcommands} is not
 * @author Erik Pförtner
 * @see Command
 * @see CommandRegistry
 * @see ParsedArgs
 * @since 0.1.0
 */
public record CommandSpec(@NotNull String name, @NotNull @Unmodifiable List<String> aliases,
                          @NotNull String description, @NotNull @Unmodifiable List<OptionSpec> options,
                          @NotNull @Unmodifiable List<PositionalSpec> positionals,
                          @NotNull @Unmodifiable List<CommandSpec> subcommands,
                          @NotNull Optional<CommandHandler> handler) {

    /**
     * Validates and copies the components.
     *
     * <p>The lists are copied, so changing a list passed in afterwards does not change the spec.
     * The checks run in the order below; the first failure is thrown.</p>
     * <ol>
     *   <li>{@code null} components and elements - {@link NullPointerException};</li>
     *   <li>the name and every alias must be valid ({@code invalid command name: '<n>'}) and
     *       distinct ({@code duplicate command name: '<n>'});</li>
     *   <li>option names are unique across all options ({@code duplicate option name: '<n>' in
     *       '<name>'});</li>
     *   <li>argument labels are unique ({@code duplicate argument label: <label> in '<name>'}); a
     *       rest argument is last ({@code argument <label> must be the last in '<name>'}); a
     *       required single follows no optional argument ({@code required argument <b> follows
     *       optional argument <a> in '<name>'});</li>
     *   <li>arguments and subcommands are exclusive ({@code command '<name>' cannot have both
     *       arguments and subcommands});</li>
     *   <li>subcommand names and aliases are unique among siblings ({@code duplicate subcommand
     *       name: '<n>' in '<name>'});</li>
     *   <li>a command without subcommands has a handler ({@code command '<name>' has neither a
     *       handler nor subcommands}).</li>
     * </ol>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * CommandSpec quit = new CommandSpec("quit", List.of("exit"), "Leave the session", List.of(), List.of(),
     *         List.of(), Optional.of(context -> Cmd.quit()));
     * }</pre>
     *
     * @param name        the primary name; must not be {@code null}
     * @param aliases     further names; must not be {@code null}
     * @param description the help description; must not be {@code null}
     * @param options     the options; must not be {@code null}
     * @param positionals the positional arguments; must not be {@code null}
     * @param subcommands the subcommands; must not be {@code null}
     * @param handler     the code to run; must not be {@code null}
     * @throws NullPointerException     if a component or a list element is {@code null}
     * @throws IllegalArgumentException if a check listed above fails
     */
    public CommandSpec {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(aliases, "aliases");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(options, "options");
        Objects.requireNonNull(positionals, "positionals");
        Objects.requireNonNull(subcommands, "subcommands");
        Objects.requireNonNull(handler, "handler");
        aliases = List.copyOf(aliases);
        options = List.copyOf(options);
        positionals = List.copyOf(positionals);
        subcommands = List.copyOf(subcommands);

        Names.requireCommandName(name);
        final Set<String> commandNames = new HashSet<>();
        commandNames.add(name);
        for (final String alias : aliases) {
            Names.requireCommandName(alias);
            if (!commandNames.add(alias)) {
                throw new IllegalArgumentException("duplicate command name: '" + alias + "'");
            }
        }

        final Set<String> optionNames = new HashSet<>();
        for (final OptionSpec option : options) {
            for (final String optionName : option.names()) {
                if (!optionNames.add(optionName)) {
                    throw new IllegalArgumentException(
                            "duplicate option name: '" + optionName + "' in '" + name + "'");
                }
            }
        }

        checkPositionals(name, positionals);

        if (!positionals.isEmpty() && !subcommands.isEmpty()) {
            throw new IllegalArgumentException(
                    "command '" + name + "' cannot have both arguments and subcommands");
        }

        final Set<String> subcommandNames = new HashSet<>();
        for (final CommandSpec subcommand : subcommands) {
            for (final String subcommandName : subcommand.names()) {
                if (!subcommandNames.add(subcommandName)) {
                    throw new IllegalArgumentException(
                            "duplicate subcommand name: '" + subcommandName + "' in '" + name + "'");
                }
            }
        }

        if (handler.isEmpty() && subcommands.isEmpty()) {
            throw new IllegalArgumentException("command '" + name + "' has neither a handler nor subcommands");
        }
    }

    /**
     * Checks the labels and the order of positional arguments.
     *
     * <p>A separate method because the compact constructor would otherwise be dominated by this
     * one check; the order rules exist so that the parser can fill arguments strictly left to right
     * without ambiguity.</p>
     *
     * @param name        the command name, for messages; must not be {@code null}
     * @param positionals the copied arguments; must not be {@code null}
     * @throws IllegalArgumentException if a label repeats, a rest argument is not last, or a required
     *                                  single follows an optional argument
     */
    private static void checkPositionals(@NotNull final String name,
                                         @NotNull final List<PositionalSpec> positionals) {
        final Set<String> labels = new HashSet<>();
        PositionalSpec firstOptional = null;
        for (int index = 0; index < positionals.size(); index++) {
            final PositionalSpec positional = positionals.get(index);
            if (!labels.add(positional.label())) {
                throw new IllegalArgumentException(
                        "duplicate argument label: <" + positional.label() + "> in '" + name + "'");
            }
            final boolean optional = switch (positional) {
                case PositionalSpec.Single<?> single -> {
                    if (single.required() && firstOptional != null) {
                        throw new IllegalArgumentException("required argument <" + single.label()
                                + "> follows optional argument <" + firstOptional.label() + "> in '" + name + "'");
                    }
                    yield !single.required();
                }
                case PositionalSpec.Rest<?> rest -> {
                    if (index != positionals.size() - 1) {
                        throw new IllegalArgumentException(
                                "argument <" + rest.label() + "> must be the last in '" + name + "'");
                    }
                    yield true;
                }
            };
            if (optional && firstOptional == null) {
                firstOptional = positional;
            }
        }
    }

    /**
     * Returns the name followed by the aliases.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Command.named("config").alias("cfg").handler(c -> Cmd.none()).build().names();   // [config, cfg]
     * }</pre>
     *
     * @return a new unmodifiable list of every name of this command, primary name first; never
     *         {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<String> names() {
        final List<String> names = new ArrayList<>(this.aliases.size() + 1);
        names.add(this.name);
        names.addAll(this.aliases);
        return List.copyOf(names);
    }

    /**
     * Returns whether this command has the given name or alias.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * config.hasName("cfg");      // true
     * config.hasName("Config");   // false: names are case-sensitive
     * }</pre>
     *
     * @param nameOrAlias the name to look for; must not be {@code null}
     * @return {@code true} if it equals the name or an alias
     * @throws NullPointerException if {@code nameOrAlias} is {@code null}
     */
    @Contract(pure = true)
    public boolean hasName(@NotNull final String nameOrAlias) {
        Objects.requireNonNull(nameOrAlias, "nameOrAlias");
        return this.name.equals(nameOrAlias) || this.aliases.contains(nameOrAlias);
    }

    /**
     * Returns the option of this command that has the given name.
     *
     * <p>Only this command's own options are searched, not those of subcommands or parents. The
     * match is exact: {@code --verb} does not find {@code --verbose}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Optional<OptionSpec> json = config.option("--json");
     * }</pre>
     *
     * @param optionName a short or long option name, dashes included; must not be {@code null}
     * @return the option, or empty if none of this command's options has that name; never
     *         {@code null}
     * @throws NullPointerException if {@code optionName} is {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<OptionSpec> option(@NotNull final String optionName) {
        Objects.requireNonNull(optionName, "optionName");
        for (final OptionSpec option : this.options) {
            if (option.names().contains(optionName)) {
                return Optional.of(option);
            }
        }
        return Optional.empty();
    }

    /**
     * Returns the direct subcommand that has the given name or alias.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Optional<CommandSpec> add = remote.subcommand("add");
     * }</pre>
     *
     * @param nameOrAlias the name to look for; must not be {@code null}
     * @return the subcommand, or empty if no direct subcommand has that name; never {@code null}
     * @throws NullPointerException if {@code nameOrAlias} is {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<CommandSpec> subcommand(@NotNull final String nameOrAlias) {
        Objects.requireNonNull(nameOrAlias, "nameOrAlias");
        for (final CommandSpec subcommand : this.subcommands) {
            if (subcommand.hasName(nameOrAlias)) {
                return Optional.of(subcommand);
            }
        }
        return Optional.empty();
    }

    /**
     * Parses arguments that follow this command's own name.
     *
     * <p>This is the entry point for an application whose whole command line is one command tree:
     * pass the {@code args} of {@code main} unchanged. It descends into subcommands, converts values
     * and checks required options and arguments. Converters run during the call, so it is not free of
     * side effects if they are not.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * public static void main(String[] args) {
     *     try {
     *         ParsedArgs parsed = ROOT.parse(List.of(args));
     *         Cmd ignored = new CommandContext.ProcessInvocation(parsed, System.out, System.err).execute();
     *     } catch (CommandException e) {
     *         System.err.println(e.getMessage());
     *         System.exit(2);
     *     }
     * }
     * }</pre>
     *
     * @param arguments the arguments after the command name; must not be {@code null} nor contain
     *                  {@code null}
     * @return the parse result, whose path starts with this command; never {@code null}
     * @throws NullPointerException if {@code arguments} or an element is {@code null}, or a converter
     *                              returns {@code null}
     * @throws CommandException     if the arguments do not match this command; the exception's path
     *                              is the command path at the point of the error
     */
    @NotNull
    public ParsedArgs parse(@NotNull final List<String> arguments) throws CommandException {
        Objects.requireNonNull(arguments, "arguments");
        return ArgumentParser.parse(this, arguments);
    }
}
