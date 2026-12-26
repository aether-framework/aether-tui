package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.view.ViewStack;
import org.jetbrains.annotations.CheckReturnValue;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The set of top-level commands of an application, and the entry point for executing and
 * completing command lines.
 *
 * <p>A registry holds {@link CommandSpec}s by name and alias. Where a command comes from does not
 * matter: a single command enters with {@link #register(CommandSpec)}, a group of commands with
 * {@link #registerAll(CommandSource)}, and every command is resolved, parsed, executed and
 * completed the same way. The registry serves both frontends of the command layer:</p>
 * <ul>
 *   <li><b>process arguments</b> - {@link #parse(List)} and
 *       {@link #execute(List, PrintStream, PrintStream)} take the {@code args} of {@code main}; the
 *       first argument names the command. Calling them is optional: an application may parse its
 *       process arguments any way it likes.</li>
 *   <li><b>interactive lines</b> - {@link #parse(String)} and {@link #execute(String, ViewStack)}
 *       take a line typed into a running session, split with shell-like quoting. The line carries
 *       no prefix: an application that marks commands with {@code /} strips it first.</li>
 *   <li><b>completion</b> - {@link #complete(CompletionRequest)} completes command names,
 *       subcommand names and option names itself and asks the completer of an option or argument
 *       for its values.</li>
 * </ul>
 *
 * <h2>Registration Rules</h2>
 * <ul>
 *   <li>Every name and alias of a registered command is unique across the registry; a conflicting
 *       registration throws {@link IllegalArgumentException} and changes nothing.</li>
 *   <li>{@link #registerAll(CommandSource)} is atomic: all commands of the source are checked
 *       against the registry and against each other before any is added.</li>
 *   <li>{@link #commands()} and completion list commands in registration order.</li>
 * </ul>
 *
 * <h2>Completion</h2>
 * <p>For the word under the cursor the registry offers, in this order of precedence: the value of
 * an option whose name is the previous word (from that option's completer); nothing for a
 * {@code --name=value} word; the names of the current command's options once the word starts with
 * {@code -}; the names of subcommands; the value of the positional argument at the cursor (from
 * its completer). Names are filtered by prefix; results of completers are passed on unfiltered.
 * An empty word never lists options.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe; confined to one thread at a time. In an interactive application that thread
 * is the event loop thread; a registry filled on {@code main} before the event loop runs is handed
 * over safely because the loop thread is started afterwards. No thread check is made. Handlers may
 * change the registry while they run, and completers may change it while completion runs.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * CommandRegistry registry = new CommandRegistry();
 * registry.register(Command.named("quit").alias("exit").handler(context -> Cmd.quit()).build());
 * registry.register(Command.named("config")
 *         .handler(context -> {
 *             if (context instanceof CommandContext.InteractiveInvocation interactive) {
 *                 interactive.stack().push(new ConfigView());
 *             }
 *             return Cmd.none();
 *         })
 *         .build());
 *
 * // process mode: myapp config
 * if (args.length > 0) {
 *     try {
 *         Cmd ignored = registry.execute(List.of(args), System.out, System.err);
 *     } catch (CommandException e) {
 *         System.err.println(e.getMessage());
 *         System.exit(2);
 *     }
 * }
 *
 * // interactive mode, in the prompt view's handle(Msg) on Enter:
 * if (text.startsWith("/")) {
 *     try {
 *         return DispatchResult.consumed(registry.execute(text.substring(1), stack));
 *     } catch (CommandException e) {
 *         output.add(e.getMessage());
 *         return DispatchResult.consumed();
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see CommandSpec
 * @see CommandSource
 * @see CompletionRequest
 * @see HelpRenderer
 * @since 0.1.0
 */
public final class CommandRegistry implements CompletionProvider {

    /**
     * The registered commands in registration order, each with the source that registered it.
     *
     * <p>A list rather than a map because registration order is observable in {@link #commands()}
     * and completion, and registries hold few commands. Confined to the registry's thread.</p>
     */
    @NotNull
    private final List<Entry> entries = new ArrayList<>();

    /**
     * Creates an empty registry.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * CommandRegistry registry = new CommandRegistry();
     * registry.registerAll(new BuiltInCommands());
     * }</pre>
     */
    public CommandRegistry() {
    }

    /**
     * Registers a single command.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * registry.register(Command.named("quit").alias("exit").handler(context -> Cmd.quit()).build());
     * }</pre>
     *
     * @param command the command; must not be {@code null}
     * @throws NullPointerException     if {@code command} is {@code null}
     * @throws IllegalArgumentException if a name or alias of {@code command} is already used by a
     *                                  registered command; the message is
     *                                  {@code command name already registered: '<n>'}, and the
     *                                  registry is unchanged
     */
    public void register(@NotNull final CommandSpec command) {
        Objects.requireNonNull(command, "command");
        requireFree(command, Set.of());
        this.entries.add(new Entry(command, null));
    }

    /**
     * Registers every command of a source, atomically.
     *
     * <p>{@link CommandSource#commands()} is called once. All commands are checked against the
     * registry and against each other before any is added; on any failure the registry is
     * unchanged. A source whose list is empty adds nothing and therefore does not count as
     * registered: it may be passed to this method again.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * CommandSource git = () -> List.of(status, commit);
     * registry.registerAll(git);
     * }</pre>
     *
     * @param source the source; must not be {@code null}
     * @throws NullPointerException     if {@code source} is {@code null}, its list is {@code null}
     *                                  (the message is {@code source returned null}), or an element
     *                                  of the list is {@code null}
     * @throws IllegalArgumentException if commands of this source are already registered
     *                                  ({@code source already registered}), or a name or alias
     *                                  conflicts with a registered command or another command of the
     *                                  source ({@code command name already registered: '<n>'})
     */
    @SuppressWarnings("ReferenceEquality")
    public void registerAll(@NotNull final CommandSource source) {
        Objects.requireNonNull(source, "source");
        for (final Entry entry : this.entries) {
            if (entry.source() == source) {
                throw new IllegalArgumentException("source already registered");
            }
        }
        final List<CommandSpec> result = source.commands();
        if (result == null) {
            throw new NullPointerException("source returned null");
        }
        final List<CommandSpec> commands = List.copyOf(result);
        final Set<String> batch = new HashSet<>();
        for (final CommandSpec command : commands) {
            requireFree(command, batch);
            batch.addAll(command.names());
        }
        for (final CommandSpec command : commands) {
            this.entries.add(new Entry(command, source));
        }
    }

    /**
     * Removes the command that has the given name or alias.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * registry.unregister("exit");   // removes "quit", whose alias is "exit"
     * }</pre>
     *
     * @param nameOrAlias a name or alias of a registered command; must not be {@code null}
     * @return {@code true} if a command was removed, {@code false} if none has that name
     * @throws NullPointerException if {@code nameOrAlias} is {@code null}
     */
    public boolean unregister(@NotNull final String nameOrAlias) {
        Objects.requireNonNull(nameOrAlias, "nameOrAlias");
        for (int index = 0; index < this.entries.size(); index++) {
            if (this.entries.get(index).spec().hasName(nameOrAlias)) {
                this.entries.remove(index);
                return true;
            }
        }
        return false;
    }

    /**
     * Removes every command a source registered.
     *
     * <p>Sources are matched by identity. Commands registered individually are never removed by
     * this method.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * int removed = registry.unregisterAll(git);   // 2
     * registry.registerAll(git);                   // register the current commands again
     * }</pre>
     *
     * @param source the source; must not be {@code null}
     * @return the number of commands removed, {@code 0} for a source that registered nothing
     * @throws NullPointerException if {@code source} is {@code null}
     */
    @SuppressWarnings("ReferenceEquality")
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int unregisterAll(@NotNull final CommandSource source) {
        Objects.requireNonNull(source, "source");
        final int before = this.entries.size();
        this.entries.removeIf(entry -> entry.source() == source);
        return before - this.entries.size();
    }

    /**
     * Returns the registered command that has the given name or alias.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * HelpText help = registry.resolve("config")
     *         .map(spec -> HelpRenderer.standard().renderCommand(List.of(spec)))
     *         .orElseGet(() -> HelpRenderer.standard().renderOverview(registry.commands()));
     * }</pre>
     *
     * @param nameOrAlias the name to look for, matched exactly and case-sensitively; must not be
     *                    {@code null}
     * @return the command, or empty if none has that name; never {@code null}
     * @throws NullPointerException if {@code nameOrAlias} is {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<CommandSpec> resolve(@NotNull final String nameOrAlias) {
        Objects.requireNonNull(nameOrAlias, "nameOrAlias");
        return find(this.entries, nameOrAlias);
    }

    /**
     * Returns the registered commands in registration order.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * HelpText overview = HelpRenderer.standard().renderOverview(registry.commands());
     * }</pre>
     *
     * @return an unmodifiable snapshot, unaffected by later registrations; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<CommandSpec> commands() {
        return this.entries.stream().map(Entry::spec).toList();
    }

    /**
     * Parses a line typed into a session.
     *
     * <p>The line is split into words with shell-like quoting ({@code "..."}, {@code '...'},
     * backslash escapes); the first word names the command. The line has no prefix - strip an
     * application prefix such as {@code /} first.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ParsedArgs parsed = registry.parse("config --scope user \"my key\"");
     * }</pre>
     *
     * @param line the line without prefix; must not be {@code null}
     * @return the parse result; never {@code null}
     * @throws NullPointerException if {@code line} is {@code null}, or a converter returns
     *                              {@code null}
     * @throws CommandException     if the quoting is broken ({@code unterminated quote},
     *                              {@code unfinished escape at end of line}), the line is blank
     *                              ({@code missing command}), the command is unknown
     *                              ({@code unknown command '<name>'}) - all with an empty path - or
     *                              the arguments do not match the command
     */
    @NotNull
    public ParsedArgs parse(@NotNull final String line) throws CommandException {
        Objects.requireNonNull(line, "line");
        return parse(LineTokenizer.tokenize(line));
    }

    /**
     * Parses process arguments whose first element names the command.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // java -cp ... MyApp config --json key
     * ParsedArgs parsed = registry.parse(List.of(args));
     * }</pre>
     *
     * @param arguments the command name followed by its arguments; must not be {@code null} nor
     *                  contain {@code null}
     * @return the parse result; never {@code null}
     * @throws NullPointerException if {@code arguments} or an element is {@code null}, or a converter
     *                              returns {@code null}
     * @throws CommandException     if {@code arguments} is empty ({@code missing command}), the
     *                              command is unknown ({@code unknown command '<name>'}) - both with
     *                              an empty path - or the arguments do not match the command
     */
    @NotNull
    public ParsedArgs parse(@NotNull final List<String> arguments) throws CommandException {
        final List<String> tokens = List.copyOf(Objects.requireNonNull(arguments, "arguments"));
        if (tokens.isEmpty()) {
            throw new CommandException("missing command");
        }
        final CommandSpec command = find(this.entries, tokens.getFirst()).orElse(null);
        if (command == null) {
            throw new CommandException("unknown command '" + tokens.getFirst() + "'");
        }
        return command.parse(tokens.subList(1, tokens.size()));
    }

    /**
     * Parses a typed line and runs its handler in an interactive invocation.
     *
     * <p>Call it on the event loop thread, typically from the prompt view's
     * {@code handle(Msg)}, and return the result as the command of the dispatch. The handler may
     * change {@code stack}; the {@code onEnter} command of a view it pushes on a started stack is
     * returned by the stack's current {@code update}, not by this method.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * try {
     *     return DispatchResult.consumed(registry.execute(text.substring(1), context.stack()));
     * } catch (CommandException e) {
     *     showError(e.getMessage());
     *     return DispatchResult.consumed();
     * }
     * }</pre>
     *
     * @param line  the line without prefix; must not be {@code null}
     * @param stack the view stack of the session; must not be {@code null}
     * @return the command the handler returned; never {@code null}
     * @throws NullPointerException if an argument is {@code null}, a converter returns {@code null},
     *                              or the handler returns {@code null}
     * @throws CommandException     if the line does not parse (see {@link #parse(String)}) or the
     *                              handler throws it
     */
    @CheckReturnValue
    @NotNull
    public Cmd execute(@NotNull final String line, @NotNull final ViewStack stack) throws CommandException {
        Objects.requireNonNull(line, "line");
        Objects.requireNonNull(stack, "stack");
        return new CommandContext.InteractiveInvocation(parse(line), stack).execute();
    }

    /**
     * Parses process arguments and runs the handler in a process invocation.
     *
     * <p>The handler runs on the calling thread and writes to {@code out} and {@code err}. The
     * command it returns is handed back unchanged; handlers of this frontend normally return
     * {@link Cmd#none()}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * public static void main(String[] args) {
     *     try {
     *         Cmd ignored = registry.execute(List.of(args), System.out, System.err);
     *     } catch (CommandException e) {
     *         System.err.println(e.getMessage());
     *         System.exit(2);
     *     }
     * }
     * }</pre>
     *
     * @param arguments the command name followed by its arguments; must not be {@code null} nor
     *                  contain {@code null}
     * @param out       the stream for results; must not be {@code null}
     * @param err       the stream for diagnostics; must not be {@code null}
     * @return the command the handler returned; never {@code null}
     * @throws NullPointerException if an argument or element is {@code null}, a converter returns
     *                              {@code null}, or the handler returns {@code null}
     * @throws CommandException     if the arguments do not parse (see {@link #parse(List)}) or the
     *                              handler throws it
     */
    @CheckReturnValue
    @NotNull
    public Cmd execute(@NotNull final List<String> arguments, @NotNull final PrintStream out,
                       @NotNull final PrintStream err) throws CommandException {
        Objects.requireNonNull(arguments, "arguments");
        Objects.requireNonNull(out, "out");
        Objects.requireNonNull(err, "err");
        return new CommandContext.ProcessInvocation(parse(arguments), out, err).execute();
    }

    /**
     * Completes the word under the cursor of a command line.
     *
     * <p>The words before the current word are walked like the parser walks arguments: the first
     * resolves the command, options that take a value skip their value, {@code --} ends the options,
     * and subcommand names descend. Then the current word is completed:</p>
     * <ol>
     *   <li>the first word - command names and aliases starting with it, in registration order;</li>
     *   <li>after an option that takes a separate value - that option's completer;</li>
     *   <li>a {@code --name=value} word - nothing;</li>
     *   <li>a word starting with {@code -}, before {@code --} - names of the current command's
     *       options starting with it, in declaration order;</li>
     *   <li>a command with subcommands - subcommand names and aliases starting with the word, or
     *       nothing after {@code --};</li>
     *   <li>otherwise - the completer of the positional argument the word would fill. Before
     *       {@code --}, candidates whose value starts with a dash and has two or more characters
     *       are left out, because the parser would read them as an option and not as the argument
     *       they were offered for; quoting does not change that. After {@code --} they are
     *       offered, so typing {@code -- } first completes such a value.</li>
     * </ol>
     * <p>An unknown command or subcommand in the words before yields nothing. Name candidates carry
     * the first line of the description.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * registry.complete(new CompletionRequest("c", 1));           // config, cfg
     * registry.complete(new CompletionRequest("config -", 8));    // -j, --json, --scope
     * registry.complete(new CompletionRequest("config --scope ", 15));   // from the scope completer
     * }</pre>
     *
     * @param request the line and cursor; must not be {@code null}
     * @return the unmodifiable candidates; never {@code null}
     * @throws NullPointerException if {@code request} is {@code null}, or a completer returns
     *                              {@code null} ({@code completer returned null}) or a list
     *                              containing {@code null}
     */
    @Override
    @NotNull
    @Unmodifiable
    public List<Candidate> complete(@NotNull final CompletionRequest request) {
        Objects.requireNonNull(request, "request");
        final List<Entry> snapshot = List.copyOf(this.entries);
        final List<String> words = request.words();
        final String word = request.word();
        if (words.isEmpty()) {
            final List<Candidate> candidates = new ArrayList<>();
            for (final Entry entry : snapshot) {
                addNames(candidates, entry.spec(), word);
            }
            return List.copyOf(candidates);
        }

        CommandSpec spec = find(snapshot, words.getFirst()).orElse(null);
        if (spec == null) {
            return List.of();
        }
        boolean endOfOptions = false;
        OptionSpec pendingValue = null;
        int operands = 0;
        for (int index = 1; index < words.size(); index++) {
            final String current = words.get(index);
            if (pendingValue != null) {
                pendingValue = null;
            } else if (!endOfOptions && current.equals("--")) {
                endOfOptions = true;
            } else if (!endOfOptions && current.length() >= 2 && current.charAt(0) == '-') {
                if (!(current.startsWith("--") && current.contains("="))) {
                    pendingValue = spec.option(current).filter(option -> !(option instanceof OptionSpec.Flag))
                            .orElse(null);
                }
            } else if (!spec.subcommands().isEmpty()) {
                if (endOfOptions) {
                    return List.of();
                }
                spec = spec.subcommand(current).orElse(null);
                if (spec == null) {
                    return List.of();
                }
            } else {
                operands++;
            }
        }

        if (pendingValue != null) {
            return ask(completerOf(pendingValue), request);
        }
        if (!endOfOptions && word.startsWith("--") && word.contains("=")) {
            return List.of();
        }
        if (!endOfOptions && word.startsWith("-")) {
            final List<Candidate> candidates = new ArrayList<>();
            for (final OptionSpec option : spec.options()) {
                for (final String name : option.names()) {
                    if (name.startsWith(word)) {
                        candidates.add(new Candidate(name, name, firstLine(option.description()), true));
                    }
                }
            }
            return List.copyOf(candidates);
        }
        if (!spec.subcommands().isEmpty()) {
            if (endOfOptions) {
                return List.of();
            }
            final List<Candidate> candidates = new ArrayList<>();
            for (final CommandSpec subcommand : spec.subcommands()) {
                addNames(candidates, subcommand, word);
            }
            return List.copyOf(candidates);
        }
        final List<PositionalSpec> positionals = spec.positionals();
        final PositionalSpec target;
        if (operands < positionals.size() && positionals.get(operands) instanceof PositionalSpec.Single<?>) {
            target = positionals.get(operands);
        } else if (!positionals.isEmpty() && positionals.getLast() instanceof PositionalSpec.Rest<?>) {
            target = positionals.getLast();
        } else {
            return List.of();
        }
        final Optional<CompletionProvider> completer = switch (target) {
            case PositionalSpec.Single<?> single -> single.completer();
            case PositionalSpec.Rest<?> rest -> rest.completer();
        };
        final List<Candidate> candidates = ask(completer, request);
        if (endOfOptions) {
            return candidates;
        }
        final List<Candidate> arguments = new ArrayList<>(candidates.size());
        for (final Candidate candidate : candidates) {
            if (!readAsOption(candidate.value())) {
                arguments.add(candidate);
            }
        }
        return arguments.size() == candidates.size() ? candidates : List.copyOf(arguments);
    }

    /**
     * Tells whether the parser reads a word before {@code --} as an option or as {@code --} itself.
     *
     * <p>The same test as the parser's: two or more characters, the first a dash. A lone {@code -}
     * is an argument. Quotes do not change it, because the parser sees the word without them.</p>
     *
     * @param word the unquoted word; must not be {@code null}
     * @return {@code true} if the word would not be read as an argument
     */
    @Contract(pure = true)
    private static boolean readAsOption(@NotNull final String word) {
        return word.length() >= 2 && word.charAt(0) == '-';
    }

    /**
     * Checks that no name or alias of a command is taken.
     *
     * @param command the command to add; must not be {@code null}
     * @param batch   names taken by earlier commands of the same {@code registerAll} call; must not
     *                be {@code null}
     * @throws IllegalArgumentException if a name is taken by a registered command or is in
     *                                  {@code batch}
     */
    private void requireFree(@NotNull final CommandSpec command, @NotNull final Set<String> batch) {
        for (final String name : command.names()) {
            if (batch.contains(name) || find(this.entries, name).isPresent()) {
                throw new IllegalArgumentException("command name already registered: '" + name + "'");
            }
        }
    }

    /**
     * Finds the command with a name or alias in a list of entries.
     *
     * <p>Takes the list as a parameter so that completion can search its snapshot.</p>
     *
     * @param in          the entries to search; must not be {@code null}
     * @param nameOrAlias the name; must not be {@code null}
     * @return the first command with that name, or empty; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static Optional<CommandSpec> find(@NotNull final List<Entry> in,
                                              @NotNull final String nameOrAlias) {
        for (final Entry entry : in) {
            if (entry.spec().hasName(nameOrAlias)) {
                return Optional.of(entry.spec());
            }
        }
        return Optional.empty();
    }

    /**
     * Adds a candidate for every name and alias of a command that starts with a prefix.
     *
     * @param candidates the list to add to; must not be {@code null}
     * @param command    the command; must not be {@code null}
     * @param prefix     the typed prefix; must not be {@code null}
     */
    private static void addNames(@NotNull final List<Candidate> candidates, @NotNull final CommandSpec command,
                                 @NotNull final String prefix) {
        final String description = firstLine(command.description());
        for (final String name : command.names()) {
            if (name.startsWith(prefix)) {
                candidates.add(new Candidate(name, name, description, true));
            }
        }
    }

    /**
     * Returns the completer of an option that takes a value.
     *
     * @param option the option; must not be {@code null}
     * @return the completer, empty for a flag or an option without one; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static Optional<CompletionProvider> completerOf(@NotNull final OptionSpec option) {
        return switch (option) {
            case OptionSpec.Flag flag -> Optional.empty();
            case OptionSpec.Value<?> value -> value.completer();
            case OptionSpec.Repeatable<?> repeatable -> repeatable.completer();
        };
    }

    /**
     * Asks a completer, if present, and checks its answer.
     *
     * @param completer the completer; must not be {@code null}
     * @param request   the request to pass on; must not be {@code null}
     * @return an unmodifiable copy of the completer's candidates, empty without a completer; never
     *         {@code null}
     * @throws NullPointerException if the completer returns {@code null} or a list containing
     *                              {@code null}
     */
    @NotNull
    @Unmodifiable
    private static List<Candidate> ask(@NotNull final Optional<CompletionProvider> completer,
                                       @NotNull final CompletionRequest request) {
        if (completer.isEmpty()) {
            return List.of();
        }
        final List<Candidate> candidates = completer.get().complete(request);
        if (candidates == null) {
            throw new NullPointerException("completer returned null");
        }
        return List.copyOf(candidates);
    }

    /**
     * Returns the text of a description before its first line break.
     *
     * @param description the description; must not be {@code null}
     * @return the first line, the whole text if it has no line break; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static String firstLine(@NotNull final String description) {
        for (int index = 0; index < description.length(); index++) {
            final char c = description.charAt(index);
            if (c == '\r' || c == '\n') {
                return description.substring(0, index);
            }
        }
        return description;
    }

    /**
     * A registered command and the source that registered it.
     *
     * @param spec   the command; must not be {@code null}
     * @param source the source, or {@code null} for a command registered individually
     */
    private record Entry(@NotNull CommandSpec spec, @Nullable CommandSource source) {
    }
}
