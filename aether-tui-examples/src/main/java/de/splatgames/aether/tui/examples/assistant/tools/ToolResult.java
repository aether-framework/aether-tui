package de.splatgames.aether.tui.examples.assistant.tools;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Objects;

/**
 * What a tool call produced.
 *
 * <h2>Thread Safety</h2>
 * <p>An immutable value; the lines are an unmodifiable copy. A result is created on a background
 * thread and read on the event loop thread.</p>
 *
 * @param success whether the call did what was asked
 * @param summary a one-line result, such as {@code Read 57 lines}; never {@code null}
 * @param lines   the output lines; never {@code null}
 * @author Erik Pförtner
 * @since 0.1.0
 */
public record ToolResult(boolean success, @NotNull String summary, @NotNull @Unmodifiable List<String> lines) {

    /**
     * Creates a result and copies the lines.
     *
     * @param success whether the call did what was asked
     * @param summary a one-line result
     * @param lines   the output lines
     * @throws NullPointerException if {@code summary}, {@code lines} or a line is {@code null}
     */
    public ToolResult {
        Objects.requireNonNull(summary, "summary");
        lines = List.copyOf(lines);
    }

    /**
     * Returns a failed result with a message and no output.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ToolResult.failure("File does not exist: pom.xl");
     * }</pre>
     *
     * @param message the reason; must not be {@code null}
     * @return a new result; never {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public static ToolResult failure(@NotNull final String message) {
        return new ToolResult(false, message, List.of());
    }
}
