package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.core.Cmd;
import org.jetbrains.annotations.CheckReturnValue;
import org.jetbrains.annotations.NotNull;

/**
 * The code a command runs once its arguments have been parsed.
 *
 * <p>A handler receives a {@link CommandContext} holding the {@link ParsedArgs} and the frontend
 * the command was started from, and returns the {@link Cmd} the invocation causes. It is the only
 * code attached to a {@link CommandSpec}: there are no annotations and no reflection, a handler is
 * an ordinary lambda or class.</p>
 *
 * <h2>Two Frontends</h2>
 * <ul>
 *   <li>{@link CommandContext.ProcessInvocation} - started from the process arguments of
 *       {@code main}. The handler runs on the caller's thread, may block, and writes its results to
 *       {@link CommandContext.ProcessInvocation#out()} and
 *       {@link CommandContext.ProcessInvocation#err()}. It normally returns {@link Cmd#none()};
 *       whatever it returns is handed back to the caller of
 *       {@link CommandRegistry#execute(java.util.List, java.io.PrintStream, java.io.PrintStream)}.</li>
 *   <li>{@link CommandContext.InteractiveInvocation} - typed into a running session. The handler
 *       runs on the event loop thread and must not block or start threads; long work is returned as
 *       {@link Cmd#run}. It may change the view stack, for example push a view.</li>
 * </ul>
 *
 * <h2>Failures</h2>
 * <p>A failure the user should see - a missing file, a rejected combination of options - is thrown
 * as {@link CommandException}. Throw it with {@code context.args().path()} when the usage of the
 * command should be shown alongside the message. Programming errors stay unchecked exceptions.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>A handler is called on the thread that executes the command; see the frontends above.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * static final PositionalSpec.Single<String> KEY = PositionalSpec.single("key");
 *
 * CommandHandler config = context -> {
 *     String key = context.args().value(KEY).orElseThrow();
 *     return switch (context) {
 *         case CommandContext.ProcessInvocation process -> {
 *             process.out().println(settings.get(key));
 *             yield Cmd.none();
 *         }
 *         case CommandContext.InteractiveInvocation interactive -> {
 *             interactive.stack().push(new ConfigView(key));
 *             yield Cmd.none();
 *         }
 *     };
 * };
 * }</pre>
 *
 * @author Erik Pförtner
 * @see CommandContext
 * @see Command#handler(CommandHandler)
 * @since 0.1.0
 */
@FunctionalInterface
public interface CommandHandler {

    /**
     * Runs the command.
     *
     * <p>Must not return {@code null}; the caller reports that as a
     * {@link NullPointerException} with the message {@code handler returned null}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * CommandHandler quit = context -> Cmd.quit();
     * }</pre>
     *
     * @param context the parsed arguments and the frontend of this invocation; never {@code null}
     * @return the command the invocation causes, {@link Cmd#none()} for none; must not be
     *         {@code null}
     * @throws CommandException if the command fails in a way the user should see
     */
    @CheckReturnValue
    @NotNull
    Cmd execute(@NotNull final CommandContext context) throws CommandException;
}
