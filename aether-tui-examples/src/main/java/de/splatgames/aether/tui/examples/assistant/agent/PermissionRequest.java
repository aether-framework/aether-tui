package de.splatgames.aether.tui.examples.assistant.agent;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Objects;

/**
 * A tool call waiting for the user's permission.
 *
 * <p>The request identifies the run it belongs to. An answer for a run that was interrupted in the
 * meantime is ignored by {@link AgentRunner#answer(long, PermissionDecision)}, so a late click never
 * runs a stale call.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>An immutable value; the preview is an unmodifiable copy.</p>
 *
 * @param run     the run the call belongs to
 * @param tool    the tool name; never {@code null}
 * @param target  the file or command; never {@code null}
 * @param preview the lines the dialog shows, such as a diff; never {@code null}
 * @param edit    whether the call edits a file, which changes the dialog's wording
 * @author Erik Pförtner
 * @since 0.1.0
 */
public record PermissionRequest(long run, @NotNull String tool, @NotNull String target,
                                @NotNull @Unmodifiable List<String> preview, boolean edit) {

    /**
     * Creates a request and copies the preview.
     *
     * @param run     the run the call belongs to
     * @param tool    the tool name
     * @param target  the file or command
     * @param preview the lines the dialog shows
     * @param edit    whether the call edits a file
     * @throws NullPointerException if a component or a preview line is {@code null}
     */
    public PermissionRequest {
        Objects.requireNonNull(tool, "tool");
        Objects.requireNonNull(target, "target");
        preview = List.copyOf(preview);
    }
}
