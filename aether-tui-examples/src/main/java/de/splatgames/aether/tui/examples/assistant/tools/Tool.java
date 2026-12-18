package de.splatgames.aether.tui.examples.assistant.tools;

import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Something the assistant can do in the working directory.
 *
 * <p>Read-only tools read real files; tools that would change something - editing a file, running a
 * command - are simulated and say so in their output. The demo never writes a file and never runs a
 * process.</p>
 *
 * <h2>Where a Tool Runs</h2>
 * <p>{@link #execute(ToolRequest, Path)} may block on file I/O, so the agent runs it on a background
 * thread through {@link de.splatgames.aether.tui.core.Cmd#run}. An implementation must therefore not
 * touch the session or any view; everything it produces goes into the returned {@link ToolResult}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Implementations are stateless and safe to call from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public interface Tool {

    /**
     * Returns the name the transcript and the permission dialog show.
     *
     * @return the tool name, such as {@code Read}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    String name();

    /**
     * Returns whether the tool only reads.
     *
     * <p>Read-only tools run without asking in every permission mode.</p>
     *
     * @return {@code true} if the tool never changes anything, even in simulation
     */
    @Contract(pure = true)
    boolean readOnly();

    /**
     * Returns whether the tool edits files.
     *
     * <p>Edits run without asking in the accept-edits mode.</p>
     *
     * @return {@code true} if the tool edits files, even in simulation
     */
    @Contract(pure = true)
    default boolean edits() {
        return false;
    }

    /**
     * Carries out a call.
     *
     * @param request          the call; must not be {@code null}
     * @param workingDirectory the directory relative paths resolve against; must not be {@code null}
     * @return the result; never {@code null}
     * @throws IOException if reading the working directory fails
     */
    @Blocking
    @NotNull
    ToolResult execute(@NotNull final ToolRequest request, @NotNull final Path workingDirectory) throws IOException;
}
