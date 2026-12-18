package de.splatgames.aether.tui.examples.assistant.agent;

import de.splatgames.aether.tui.examples.assistant.session.TodoItem;
import de.splatgames.aether.tui.examples.assistant.tools.ToolRequest;
import de.splatgames.aether.tui.examples.assistant.tools.ToolResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * One step of a scripted answer.
 *
 * <p>{@link ScriptedAgent} turns a prompt into a list of steps, and {@link AgentRunner} plays them
 * one after the other: it waits while the assistant "thinks", streams text, updates the todo list
 * and calls tools, asking for permission where the mode requires it.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Every implementation is an immutable record. The function of {@link Summarize} runs on the
 * event loop thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public sealed interface Step {

    /**
     * Waits for the model's thinking time; the status line says the assistant is thinking meanwhile.
     */
    record Think() implements Step {
    }

    /**
     * Streams a fixed answer.
     *
     * @param markdown the answer; never {@code null}
     */
    record Say(@NotNull String markdown) implements Step {

        /**
         * Creates the step.
         *
         * @param markdown the answer
         * @throws NullPointerException if {@code markdown} is {@code null}
         */
        public Say {
            Objects.requireNonNull(markdown, "markdown");
        }
    }

    /**
     * Streams an answer built from the result of the previous tool call.
     *
     * @param text builds the answer from the last result; never {@code null}
     */
    record Summarize(@NotNull Function<ToolResult, String> text) implements Step {

        /**
         * Creates the step.
         *
         * @param text builds the answer from the last result
         * @throws NullPointerException if {@code text} is {@code null}
         */
        public Summarize {
            Objects.requireNonNull(text, "text");
        }
    }

    /**
     * Replaces the todo list.
     *
     * @param items the new todos in order; never {@code null}
     */
    record Todos(@NotNull @Unmodifiable List<TodoItem> items) implements Step {

        /**
         * Creates the step and copies the items.
         *
         * @param items the new todos in order
         * @throws NullPointerException if {@code items} or an item is {@code null}
         */
        public Todos {
            items = List.copyOf(items);
        }
    }

    /**
     * Calls a tool.
     *
     * @param request the call; never {@code null}
     */
    record Use(@NotNull ToolRequest request) implements Step {

        /**
         * Creates the step.
         *
         * @param request the call
         * @throws NullPointerException if {@code request} is {@code null}
         */
        public Use {
            Objects.requireNonNull(request, "request");
        }
    }
}
