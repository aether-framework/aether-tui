/**
 * The command layer of Aether TUI: a reflection-free command model, a registry, argument parsing
 * for process arguments and typed lines, live completion and help rendering.
 *
 * <p>Commands are described with plain method calls - no annotations, no reflection - as immutable
 * {@link de.splatgames.aether.tui.command.CommandSpec}s. One model serves two frontends: the
 * {@code args} of {@code main}, and slash commands typed into a running session. A command that
 * opens a screen is an ordinary handler that pushes a view onto the
 * {@link de.splatgames.aether.tui.view.ViewStack}.</p>
 *
 * <h2>Types</h2>
 * <ul>
 *   <li>{@link de.splatgames.aether.tui.command.Command} - the fluent builder;</li>
 *   <li>{@link de.splatgames.aether.tui.command.CommandSpec},
 *       {@link de.splatgames.aether.tui.command.OptionSpec},
 *       {@link de.splatgames.aether.tui.command.PositionalSpec} - the model: commands, flags,
 *       single-value and repeatable options, single and rest arguments;</li>
 *   <li>{@link de.splatgames.aether.tui.command.CommandHandler},
 *       {@link de.splatgames.aether.tui.command.CommandContext} - the code a command runs and the
 *       invocation it runs in, from process arguments or interactive;</li>
 *   <li>{@link de.splatgames.aether.tui.command.ParsedArgs} - typed parse results;</li>
 *   <li>{@link de.splatgames.aether.tui.command.CommandException} - failures the user should
 *       see;</li>
 *   <li>{@link de.splatgames.aether.tui.command.CommandRegistry},
 *       {@link de.splatgames.aether.tui.command.CommandSource} - the source-agnostic set of
 *       top-level commands;</li>
 *   <li>{@link de.splatgames.aether.tui.command.CompletionProvider},
 *       {@link de.splatgames.aether.tui.command.CompletionRequest},
 *       {@link de.splatgames.aether.tui.command.Candidate} - live completion;</li>
 *   <li>{@link de.splatgames.aether.tui.command.HelpRenderer},
 *       {@link de.splatgames.aether.tui.command.HelpText} - help as structured, styleable text.</li>
 * </ul>
 *
 * <h2>Syntax</h2>
 * <ul>
 *   <li>Command names are case-sensitive; option names are {@code -x} or {@code --long-name};
 *       there is no clustering, no abbreviation and no negation.</li>
 *   <li>Options may be mixed with operands; a value option takes the next argument or the text
 *       after {@code =}; {@code --} ends the options; a group's options precede its subcommand.</li>
 *   <li>A typed line is split like a POSIX shell splits words: whitespace separates,
 *       {@code '...'} is literal, {@code "..."} honors {@code \"} and {@code \\}, and a backslash
 *       escapes one character. There is no variable expansion and no globbing.</li>
 * </ul>
 *
 * <h2>Threading</h2>
 * <p>The model records are immutable if the handlers, converters and completers they hold are. The
 * builder and the registry are confined to one thread - in a session the event loop thread. An
 * interactive handler and every completer run on that thread and must not block; a process handler
 * runs on the caller's thread and may.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * static final PositionalSpec.Single<String> NAME = PositionalSpec.single("name")
 *         .withCompleter(request -> Stream.of("red", "green", "blue")
 *                 .filter(color -> color.startsWith(request.word()))
 *                 .map(Candidate::of)
 *                 .toList());
 *
 * CommandRegistry registry = new CommandRegistry();
 * registry.register(Command.named("color")
 *         .description("Change the accent color")
 *         .subcommand(Command.named("set").positional(NAME).handler(context -> {
 *             accent = context.args().value(NAME).orElseThrow();
 *             return Cmd.none();
 *         }).build())
 *         .build());
 * registry.register(Command.named("quit").handler(context -> Cmd.quit()).build());
 *
 * // in the prompt view: Enter on "/color set red"
 * Cmd command = registry.execute("color set red", stack);
 *
 * // Tab on "/color set g" (cursor at the end)
 * String text = "/color set g";
 * CompletionRequest request = new CompletionRequest(text.substring(1), text.length() - 1);
 * List<Candidate> candidates = registry.complete(request);            // [green]
 * String completed = "/" + request.apply(candidates.getFirst()).line(); // "/color set green "
 * }</pre>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
package de.splatgames.aether.tui.command;
