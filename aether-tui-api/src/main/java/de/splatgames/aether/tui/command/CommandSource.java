package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;

/**
 * A group of commands that enters a {@link CommandRegistry} together and can leave it together.
 *
 * <p>The registry does not care where a command comes from: built-in commands, commands of the
 * application and commands of an optional feature all enter through the same
 * {@link CommandRegistry#register(CommandSpec)} or {@link CommandRegistry#registerAll(CommandSource)}.
 * A source is how code groups them, so that a feature can add its commands in one step and remove
 * them again with {@link CommandRegistry#unregisterAll(CommandSource)}. Sources are composed in
 * code when the application is built; there is no loading of commands from JAR files at run
 * time.</p>
 *
 * <h2>Contract</h2>
 * <ul>
 *   <li>{@link #commands()} is called exactly once per {@code registerAll}; the result is a
 *       snapshot. A source whose commands change is registered again with {@code unregisterAll}
 *       followed by {@code registerAll}.</li>
 *   <li>The list may be empty. It must not be {@code null} nor contain {@code null}; the registry
 *       reports either as a {@link NullPointerException} and stays unchanged.</li>
 *   <li>An exception thrown by {@code commands()} propagates and leaves the registry
 *       unchanged.</li>
 *   <li>The registry remembers the source object by identity.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Called on the thread that registers the source, the registry's thread.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * final class GitCommands implements CommandSource {
 *     private final Repository repository;
 *
 *     GitCommands(Repository repository) {
 *         this.repository = repository;
 *     }
 *
 *     @Override
 *     public List<CommandSpec> commands() {
 *         return List.of(
 *                 Command.named("status").handler(context -> showStatus(context, repository)).build(),
 *                 Command.named("commit").positional(MESSAGE).handler(context -> commit(context, repository)).build());
 *     }
 * }
 *
 * CommandSource git = new GitCommands(repository);
 * registry.registerAll(git);          // status and commit become available
 * // later, when the repository is closed:
 * registry.unregisterAll(git);        // both are gone again
 * }</pre>
 *
 * @author Erik Pförtner
 * @see CommandRegistry#registerAll(CommandSource)
 * @see CommandRegistry#unregisterAll(CommandSource)
 * @since 0.1.0
 */
@FunctionalInterface
public interface CommandSource {

    /**
     * Returns the commands of this source.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * CommandSource builtIns = () -> List.of(quit, help);
     * }</pre>
     *
     * @return the commands in registration order, possibly empty; must not be {@code null} nor
     *         contain {@code null}
     */
    @NotNull
    @Unmodifiable
    List<CommandSpec> commands();
}
