package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Renders help for commands from their model into a {@link HelpText}.
 *
 * <p>A renderer never writes to standard output or anywhere else: it returns structured help, and
 * the same result serves an overlay view and linear process output. Everything it shows comes from
 * the {@link CommandSpec}s - names, aliases, descriptions, options, arguments and subcommands - so
 * help cannot drift from what the parser accepts.</p>
 *
 * <h2>Operations</h2>
 * <ul>
 *   <li>{@link #renderCommand(List)} - usage and details of one command, given as its path from the
 *       root so that a subcommand's usage reads {@code remote add <name>};</li>
 *   <li>{@link #renderOverview(List)} - a list of commands with their descriptions;</li>
 *   <li>{@link #standard()} - the built-in renderer.</li>
 * </ul>
 *
 * <h2>Where Paths Come From</h2>
 * <ul>
 *   <li>{@link ParsedArgs#path()} - help for the command being run;</li>
 *   <li>{@link CommandException#path()} - usage for the command a failure belongs to;</li>
 *   <li>{@code List.of(registry.resolve(name).orElseThrow())} - help for a top-level command by
 *       name.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>The standard renderer is stateless and may be used from any thread. Rendering a default value
 * calls its {@code toString()}.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * static final PositionalSpec.Rest<String> TOPIC = PositionalSpec.rest("command");
 *
 * CommandSpec help = Command.named("help")
 *         .description("Show help for commands")
 *         .positional(TOPIC)
 *         .handler(context -> {
 *             HelpRenderer renderer = HelpRenderer.standard();
 *             List<String> topic = context.args().values(TOPIC);
 *             HelpText text = topic.isEmpty()
 *                     ? renderer.renderOverview(registry.commands())
 *                     : renderer.renderCommand(List.of(registry.resolve(topic.getFirst())
 *                             .orElseThrow(() -> new CommandException("unknown command '" + topic.getFirst() + "'"))));
 *             if (context instanceof CommandContext.ProcessInvocation process) {
 *                 process.out().print(text.plainText());
 *             }
 *             return Cmd.none();
 *         })
 *         .build();
 * }</pre>
 *
 * @author Erik Pförtner
 * @see HelpText
 * @see CommandSpec
 * @since 0.1.0
 */
public interface HelpRenderer {

    /**
     * Renders the help of one command.
     *
     * <p>The standard renderer produces blocks separated by one blank line: the usage line; the
     * description; the aliases; and the sections {@code Arguments:}, {@code Options:} and
     * {@code Commands:} - each block only if it has content.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * HelpText usage = HelpRenderer.standard().renderCommand(List.of(remote, add));
     * // Usage: remote add <name> <url>
     * // ...
     * }</pre>
     *
     * @param path the command and its ancestors, root first; must not be {@code null}, empty or
     *             contain {@code null}; each element after the first must be a subcommand of the
     *             element before it
     * @return the help; never {@code null}
     * @throws NullPointerException     if {@code path} or an element is {@code null}
     * @throws IllegalArgumentException if {@code path} is empty ({@code path is empty}) or an element
     *                                  is not a subcommand of its predecessor
     *                                  ({@code '<child>' is not a subcommand of '<parent>'})
     */
    @NotNull
    HelpText renderCommand(@NotNull final List<CommandSpec> path);

    /**
     * Renders a list of commands with their names, aliases and descriptions.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * System.out.print(HelpRenderer.standard().renderOverview(registry.commands()).plainText());
     * // Commands:
     * //   help        Show help for commands
     * //   quit, exit  Leave the session
     * }</pre>
     *
     * @param commands the commands in display order; must not be {@code null} nor contain
     *                 {@code null}
     * @return the help, without lines for an empty list; never {@code null}
     * @throws NullPointerException if {@code commands} or an element is {@code null}
     */
    @NotNull
    HelpText renderOverview(@NotNull final List<CommandSpec> commands);

    /**
     * Returns the built-in renderer.
     *
     * <p>Every call returns the same stateless instance.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * HelpRenderer renderer = HelpRenderer.standard();
     * }</pre>
     *
     * @return the shared standard renderer; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    static HelpRenderer standard() {
        return StandardHelpRenderer.INSTANCE;
    }
}
