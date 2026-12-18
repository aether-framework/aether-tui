package de.splatgames.aether.tui.examples.assistant.tools;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The tools the assistant can use, looked up by name.
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable after construction; safe to share.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class Toolbox {

    /** The tools by name, in the order they were given. */
    @NotNull
    @Unmodifiable
    private final Map<String, Tool> tools;

    /**
     * Creates a toolbox.
     *
     * @param tools the tools; names must be distinct; must not be {@code null}
     * @throws IllegalArgumentException if two tools share a name
     * @throws NullPointerException     if {@code tools} or a tool is {@code null}
     */
    public Toolbox(@NotNull final List<? extends Tool> tools) {
        final Map<String, Tool> byName = new LinkedHashMap<>();
        for (final Tool tool : tools) {
            if (byName.putIfAbsent(tool.name(), tool) != null) {
                throw new IllegalArgumentException("duplicate tool name: " + tool.name());
            }
        }
        this.tools = Collections.unmodifiableMap(byName);
    }

    /**
     * Returns every tool.
     *
     * @return the tools in the order they were given; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<Tool> tools() {
        return List.copyOf(this.tools.values());
    }

    /**
     * Returns the toolbox with every tool of the demo.
     *
     * @return a new toolbox with Read, Glob, Grep, Update and Bash; never {@code null}
     */
    @Contract(value = "-> new", pure = true)
    @NotNull
    public static Toolbox standard() {
        return new Toolbox(List.of(new ReadTool(), new GlobTool(), new GrepTool(), new EditTool(), new BashTool()));
    }

    /**
     * Returns the tool with a name.
     *
     * @param name the tool name; must not be {@code null}
     * @return the tool, or empty if there is none; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<Tool> find(@NotNull final String name) {
        return Optional.ofNullable(this.tools.get(name));
    }
}
