package de.splatgames.aether.tui.examples.assistant.tools;

import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Shows a shell command and its output - without running it.
 *
 * <p>The target is the command; the payload is the output the scripted assistant expects. The call
 * waits a moment, as a real command would take a while, and returns that output. No process is ever
 * started.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; safe to call from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class BashTool implements Tool {

    /** How long a simulated command takes, in milliseconds. */
    private static final long SIMULATED_MILLIS = 1_500;

    /**
     * Creates the tool.
     */
    public BashTool() {
    }

    /**
     * Returns {@code Bash}.
     *
     * @return the tool name; never {@code null}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public String name() {
        return "Bash";
    }

    /**
     * Returns {@code false}: a command could change anything.
     *
     * @return {@code false}
     */
    @Override
    @Contract(pure = true)
    public boolean readOnly() {
        return false;
    }

    /**
     * Waits briefly and returns the scripted output.
     *
     * <p>The wait ends early with a failure if the background thread is interrupted, which happens
     * when the user interrupts the assistant.</p>
     *
     * @param request          the call; its payload is the output; must not be {@code null}
     * @param workingDirectory ignored
     * @return the scripted output, or a failure if interrupted; never {@code null}
     */
    @Override
    @Blocking
    @NotNull
    public ToolResult execute(@NotNull final ToolRequest request, @NotNull final Path workingDirectory) {
        Objects.requireNonNull(request, "request");
        try {
            Thread.sleep(SIMULATED_MILLIS);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return ToolResult.failure("Interrupted");
        }
        return new ToolResult(true, "Ran " + request.target() + " (simulated - nothing was executed)",
                request.payload());
    }
}
