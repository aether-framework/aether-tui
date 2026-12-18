package de.splatgames.aether.tui.examples.assistant.tools;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Objects;

/**
 * A tool call the assistant wants to make.
 *
 * <p>{@code target} is what the call shows in the transcript - {@code Read(pom.xml)},
 * {@code Bash(mvn test)}. {@code payload} carries what a simulated tool needs to produce its
 * output, such as the lines of a proposed diff; the read-only tools ignore it.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>An immutable value; the payload is an unmodifiable copy.</p>
 *
 * @param tool    the tool name, such as {@code Read}; never {@code null}
 * @param target  the path, pattern or command the call works on; never {@code null}
 * @param payload extra lines for simulated tools; never {@code null}
 * @author Erik Pförtner
 * @since 0.1.0
 */
public record ToolRequest(@NotNull String tool, @NotNull String target,
                          @NotNull @Unmodifiable List<String> payload) {

    /**
     * Creates a request and copies the payload.
     *
     * @param tool    the tool name
     * @param target  the path, pattern or command
     * @param payload extra lines for simulated tools
     * @throws NullPointerException if a component or a payload line is {@code null}
     */
    public ToolRequest {
        Objects.requireNonNull(tool, "tool");
        Objects.requireNonNull(target, "target");
        payload = List.copyOf(payload);
    }
}
