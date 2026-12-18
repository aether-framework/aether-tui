package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.view.ViewStack;
import org.jetbrains.annotations.CheckReturnValue;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.io.PrintStream;
import java.util.Objects;

/**
 * One invocation of a command: its parsed arguments and the frontend it was started from.
 *
 * <p>The same {@link CommandSpec} serves two frontends, and the context tells a
 * {@link CommandHandler} which one it runs in:</p>
 * <ul>
 *   <li>{@link ProcessInvocation} - started from process arguments, before or instead of an
 *       interactive session. The handler runs on the caller's thread, may block, and writes to the
 *       streams the application chose - never to {@code System.out} directly.</li>
 *   <li>{@link InteractiveInvocation} - typed into a running session. The handler runs on the event
 *       loop thread, must not block, and may change the {@link ViewStack}: a command that opens a
 *       view simply pushes it.</li>
 * </ul>
 * <p>The interface is sealed, so a handler switches over the two cases without a
 * {@code default}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Both records are immutable references; the streams and the stack they hold follow their own
 * rules - a {@link ViewStack} is confined to the event loop thread.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * CommandSpec help = Command.named("help")
 *         .positional(TOPIC)
 *         .handler(context -> {
 *             HelpText text = HelpRenderer.standard().renderOverview(registry.commands());
 *             return switch (context) {
 *                 case CommandContext.ProcessInvocation process -> {
 *                     process.out().print(text.plainText());
 *                     yield Cmd.none();
 *                 }
 *                 case CommandContext.InteractiveInvocation interactive -> {
 *                     interactive.stack().push(new HelpView(text));   // a modal overlay
 *                     yield Cmd.none();
 *                 }
 *             };
 *         })
 *         .build();
 * }</pre>
 *
 * @author Erik Pförtner
 * @see CommandHandler
 * @see CommandRegistry
 * @since 0.1.0
 */
public sealed interface CommandContext
        permits CommandContext.ProcessInvocation, CommandContext.InteractiveInvocation {

    /**
     * Returns the parsed arguments of this invocation.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * String key = context.args().value(KEY).orElseThrow();
     * }</pre>
     *
     * @return the parse result; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    ParsedArgs args();

    /**
     * Runs the handler of the parsed command with this context.
     *
     * <p>Calls {@code args().handler().execute(this)}. Exceptions of the handler propagate
     * unchanged.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ParsedArgs parsed = root.parse(List.of(args));
     * Cmd command = new CommandContext.ProcessInvocation(parsed, System.out, System.err).execute();
     * }</pre>
     *
     * @return the command the handler returned; never {@code null}
     * @throws CommandException     if the handler throws it
     * @throws NullPointerException if the handler returns {@code null}; the message is
     *                              {@code handler returned null}
     */
    @CheckReturnValue
    @NotNull
    default Cmd execute() throws CommandException {
        final Cmd command = args().handler().execute(this);
        if (command == null) {
            throw new NullPointerException("handler returned null");
        }
        return command;
    }

    /**
     * An invocation from process arguments, with the output streams the handler writes to.
     *
     * <p>The handler runs on the thread that called {@link #execute()} and may block. The
     * {@link Cmd} it returns is handed back to that caller, who decides what to do with it -
     * usually nothing, since handlers of this frontend return {@link Cmd#none()} by convention.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * ByteArrayOutputStream buffer = new ByteArrayOutputStream();
     * PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8);
     * Cmd ignored = new CommandContext.ProcessInvocation(parsed, out, System.err).execute();
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable references.</p>
     *
     * @param args the parsed arguments; must not be {@code null}
     * @param out  the stream for results; must not be {@code null}
     * @param err  the stream for diagnostics; must not be {@code null}
     */
    record ProcessInvocation(@NotNull ParsedArgs args, @NotNull PrintStream out, @NotNull PrintStream err)
            implements CommandContext {

        /**
         * Validates the components.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * CommandContext context = new CommandContext.ProcessInvocation(parsed, System.out, System.err);
         * }</pre>
         *
         * @param args the parsed arguments; must not be {@code null}
         * @param out  the stream for results; must not be {@code null}
         * @param err  the stream for diagnostics; must not be {@code null}
         * @throws NullPointerException if a component is {@code null}; the message names it
         */
        public ProcessInvocation {
            Objects.requireNonNull(args, "args");
            Objects.requireNonNull(out, "out");
            Objects.requireNonNull(err, "err");
        }
    }

    /**
     * An invocation typed into a running session, with the view stack the handler may change.
     *
     * <p>The handler runs on the event loop thread: it must not block and must not start threads;
     * work that takes time is returned as {@link Cmd#run}. It may push, pop or replace views. A
     * push of a view already on the stack throws {@link IllegalArgumentException}, which
     * propagates. Once the stack has started, the {@code onEnter} command of a pushed view is
     * returned by the stack's current {@code update}, not by the handler.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * CommandHandler config = context -> {
     *     if (context instanceof CommandContext.InteractiveInvocation interactive) {
     *         interactive.stack().push(new ConfigView());
     *     }
     *     return Cmd.none();
     * };
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Use only on the event loop thread, to which the stack is confined.</p>
     *
     * @param args  the parsed arguments; must not be {@code null}
     * @param stack the view stack of the session; must not be {@code null}
     */
    record InteractiveInvocation(@NotNull ParsedArgs args, @NotNull ViewStack stack) implements CommandContext {

        /**
         * Validates the components.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * Cmd command = new CommandContext.InteractiveInvocation(registry.parse(line), stack).execute();
         * }</pre>
         *
         * @param args  the parsed arguments; must not be {@code null}
         * @param stack the view stack of the session; must not be {@code null}
         * @throws NullPointerException if a component is {@code null}; the message names it
         */
        public InteractiveInvocation {
            Objects.requireNonNull(args, "args");
            Objects.requireNonNull(stack, "stack");
        }
    }
}
