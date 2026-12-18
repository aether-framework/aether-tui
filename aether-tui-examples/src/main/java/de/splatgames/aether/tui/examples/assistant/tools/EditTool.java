package de.splatgames.aether.tui.examples.assistant.tools;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NonBlocking;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Shows an edit to a file - without making it.
 *
 * <p>The target is the file; the payload is the diff the assistant proposes, one line per entry
 * starting with {@code +}, {@code -} or a space. The call returns that diff as its output and never
 * touches the file, so the demo can run in any directory without changing it.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; safe to call from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class EditTool implements Tool {

    /**
     * Creates the tool.
     */
    public EditTool() {
    }

    /**
     * Returns {@code Update}.
     *
     * @return the tool name; never {@code null}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public String name() {
        return "Update";
    }

    /**
     * Returns {@code false}: an edit would change a file.
     *
     * @return {@code false}
     */
    @Override
    @Contract(pure = true)
    public boolean readOnly() {
        return false;
    }

    /**
     * Returns {@code true}: this tool edits files.
     *
     * @return {@code true}
     */
    @Override
    @Contract(pure = true)
    public boolean edits() {
        return true;
    }

    /**
     * Returns the proposed diff as the result, without changing the file.
     *
     * @param request          the call; its payload is the diff; must not be {@code null}
     * @param workingDirectory ignored
     * @return a successful result whose lines are the diff; never {@code null}
     */
    @Override
    @NonBlocking
    @NotNull
    public ToolResult execute(@NotNull final ToolRequest request, @NotNull final Path workingDirectory) {
        Objects.requireNonNull(request, "request");
        long added = 0;
        long removed = 0;
        for (final String line : request.payload()) {
            if (line.startsWith("+")) {
                added++;
            } else if (line.startsWith("-")) {
                removed++;
            }
        }
        return new ToolResult(true, "Updated " + request.target() + " with " + added
                + (added == 1 ? " addition" : " additions") + " and " + removed
                + (removed == 1 ? " removal" : " removals") + " (simulated - no file was changed)",
                request.payload());
    }
}
