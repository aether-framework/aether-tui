package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.Serial;
import java.util.List;
import java.util.Objects;

/**
 * A failure of a command that the user should see: input that does not parse, or a handler that
 * cannot do what was asked.
 *
 * <p>Wrong input is not a programming error, so it is reported with this checked exception rather
 * than one of the standard unchecked ones. The message is written for the user, for example
 * {@code unknown option '--jsn' for 'config'} or {@code missing required argument <key> for
 * 'config'}.</p>
 *
 * <h2>Printable Messages</h2>
 * <p>The message repeats what the user typed, and an application prints it to standard error, where
 * it does not pass through the screen buffer. Every constructor therefore stores the message with
 * each control character, U+2028, U+2029, character that changes the direction of text, and
 * unpaired surrogate written as a backslash, {@code u} and four upper-case hex digits: an
 * {@code ESC} in a mistyped command name appears as the six characters {@code \}{@code u001B} and
 * does not reach the terminal. This applies to messages a handler passes as well, so a message
 * meant to span several lines is printed as one line with escapes; print such text separately.
 * The cause keeps its own message unchanged.</p>
 *
 * <h2>The Command Path</h2>
 * <p>{@link #path()} names the command the failure belongs to, root first - {@code [remote, add]}
 * for an error in {@code remote add}. An application uses it to show the usage of exactly that
 * command, with {@link HelpRenderer#renderCommand(List)}. The path is empty when no command is
 * involved: an unknown top-level command, a quoting error in the line, a handler failure thrown
 * without a path.</p>
 * <ul>
 *   <li>The parser always attaches the path as it stood when the error was detected.</li>
 *   <li>A handler that wants the usage shown throws with {@code context.args().path()}.</li>
 *   <li>The path is not serialized: after deserialization it is empty.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>The path is immutable; the exception may be handed to another thread as any exception
 * can.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try {
 *     Cmd ignored = registry.execute(List.of(args), System.out, System.err);
 * } catch (CommandException e) {
 *     System.err.println("error: " + e.getMessage());
 *     HelpText help = e.path().isEmpty()
 *             ? HelpRenderer.standard().renderOverview(registry.commands())
 *             : HelpRenderer.standard().renderCommand(e.path());
 *     System.err.print(help.plainText());
 *     System.exit(2);
 * }
 *
 * // inside a handler:
 * if (!Files.exists(file)) {
 *     throw new CommandException("no such file: " + file, context.args().path());
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see CommandRegistry
 * @see HelpRenderer
 * @since 0.1.0
 */
public final class CommandException extends Exception {

    /**
     * The serialization version of this class.
     */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * The command path, root first; {@code null} only after deserialization.
     *
     * <p>Transient because specs are not serializable; {@link #path()} maps the missing value to an
     * empty list.</p>
     */
    @Nullable
    private final transient List<CommandSpec> path;

    /**
     * Creates an exception without a command path.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * throw new CommandException("nothing to undo");
     * }</pre>
     *
     * @param message the message for the user; must not be {@code null}; stored with control
     *                characters escaped, see the class description
     * @throws NullPointerException if {@code message} is {@code null}
     */
    public CommandException(@NotNull final String message) {
        super(PrintableText.escape(Objects.requireNonNull(message, "message")));
        this.path = List.of();
    }

    /**
     * Creates an exception without a command path, caused by another exception.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * try {
     *     return Files.readString(file);
     * } catch (IOException e) {
     *     throw new CommandException("cannot read " + file, e);
     * }
     * }</pre>
     *
     * @param message the message for the user; must not be {@code null}; stored with control
     *                characters escaped, see the class description
     * @param cause   the underlying exception; must not be {@code null}
     * @throws NullPointerException if {@code message} or {@code cause} is {@code null}
     */
    public CommandException(@NotNull final String message, @NotNull final Throwable cause) {
        super(PrintableText.escape(Objects.requireNonNull(message, "message")),
                Objects.requireNonNull(cause, "cause"));
        this.path = List.of();
    }

    /**
     * Creates an exception belonging to a command path.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * throw new CommandException("the value must not be empty", context.args().path());
     * }</pre>
     *
     * @param message the message for the user; must not be {@code null}; stored with control
     *                characters escaped, see the class description
     * @param path    the command path, root first; must not be {@code null} nor contain {@code null};
     *                copied
     * @throws NullPointerException if {@code message}, {@code path} or an element of it is
     *                              {@code null}
     */
    public CommandException(@NotNull final String message, @NotNull final List<CommandSpec> path) {
        super(PrintableText.escape(Objects.requireNonNull(message, "message")));
        this.path = List.copyOf(Objects.requireNonNull(path, "path"));
    }

    /**
     * Creates an exception belonging to a command path, caused by another exception.
     *
     * <p>Package-private: the parser uses it to keep a converter's
     * {@link IllegalArgumentException} or {@link java.time.DateTimeException} as the cause of an
     * invalid value.</p>
     *
     * @param message the message for the user; must not be {@code null}; stored with control
     *                characters escaped, see the class description
     * @param path    the command path, root first; must not be {@code null}; copied
     * @param cause   the underlying exception; must not be {@code null}
     * @throws NullPointerException if an argument or an element of {@code path} is {@code null}
     */
    CommandException(@NotNull final String message, @NotNull final List<CommandSpec> path,
                     @NotNull final Throwable cause) {
        super(PrintableText.escape(Objects.requireNonNull(message, "message")),
                Objects.requireNonNull(cause, "cause"));
        this.path = List.copyOf(Objects.requireNonNull(path, "path"));
    }

    /**
     * Returns the command path this failure belongs to, root first.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // for "remote add" without arguments:
     * e.getMessage();                                        // "missing required argument <name> for 'remote add'"
     * e.path().stream().map(CommandSpec::name).toList();     // [remote, add]
     * }</pre>
     *
     * @return the unmodifiable path; empty if no command is involved or after deserialization; never
     *         {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<CommandSpec> path() {
        return this.path == null ? List.of() : this.path;
    }
}
