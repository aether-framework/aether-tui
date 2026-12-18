package de.splatgames.aether.tui.examples.assistant.transcript;

import de.splatgames.aether.tui.examples.assistant.session.Model;
import de.splatgames.aether.tui.examples.assistant.session.TodoItem;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import java.util.Objects;

/**
 * One block of the conversation transcript.
 *
 * <p>The transcript is a list of these values, oldest first. They hold content only; how a block
 * looks - bullets, indentation, colors, wrapping - is decided when the transcript is drawn, so the
 * same transcript renders correctly at any terminal width.</p>
 *
 * <h2>Kinds of Blocks</h2>
 * <ul>
 *   <li>{@link Welcome} - the banner at the top of a session;</li>
 *   <li>{@link UserPrompt} - a line the user submitted;</li>
 *   <li>{@link AssistantText} - an answer in Markdown, possibly still streaming;</li>
 *   <li>{@link ToolCall} - a tool the assistant used, with its state and output;</li>
 *   <li>{@link TodoList} - the assistant's todo list after a change;</li>
 *   <li>{@link Notice} - a short line from the application, such as a command result;</li>
 *   <li>{@link TurnSummary} - how long the assistant worked on a prompt and when it was done.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Every implementation is an immutable record; lists are unmodifiable copies.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public sealed interface Entry {

    /**
     * The banner at the top of a session.
     *
     * @param workingDirectory the directory the assistant works in; never {@code null}
     * @param model            the model when the banner was added; never {@code null}
     */
    record Welcome(@NotNull Path workingDirectory, @NotNull Model model) implements Entry {

        /**
         * Creates the banner.
         *
         * @param workingDirectory the directory the assistant works in
         * @param model            the model when the banner was added
         * @throws NullPointerException if a component is {@code null}
         */
        public Welcome {
            Objects.requireNonNull(workingDirectory, "workingDirectory");
            Objects.requireNonNull(model, "model");
        }
    }

    /**
     * A line the user submitted, either a prompt or a slash command.
     *
     * @param text the submitted line; never {@code null}
     */
    record UserPrompt(@NotNull String text) implements Entry {

        /**
         * Creates the block.
         *
         * @param text the submitted line
         * @throws NullPointerException if {@code text} is {@code null}
         */
        public UserPrompt {
            Objects.requireNonNull(text, "text");
        }
    }

    /**
     * An answer of the assistant.
     *
     * @param markdown  the answer text in the Markdown subset the transcript understands; never
     *                  {@code null}
     * @param streaming whether more text is still arriving
     */
    record AssistantText(@NotNull String markdown, boolean streaming) implements Entry {

        /**
         * Creates the block.
         *
         * @param markdown  the answer text
         * @param streaming whether more text is still arriving
         * @throws NullPointerException if {@code markdown} is {@code null}
         */
        public AssistantText {
            Objects.requireNonNull(markdown, "markdown");
        }
    }

    /**
     * A tool the assistant used.
     *
     * @param tool    the tool name, such as {@code Read}; never {@code null}
     * @param target  what the tool works on, such as a path or a command; never {@code null}
     * @param state   where the call stands; never {@code null}
     * @param summary a one-line result, such as {@code Read 57 lines}; empty while nothing is known;
     *                never {@code null}
     * @param output  the output lines; never {@code null}
     * @param diff    whether {@code output} is a diff whose lines start with {@code +} or {@code -}
     */
    record ToolCall(@NotNull String tool, @NotNull String target, @NotNull ToolState state,
                    @NotNull String summary, @NotNull @Unmodifiable List<String> output, boolean diff)
            implements Entry {

        /**
         * Creates the block and copies the output.
         *
         * @param tool    the tool name
         * @param target  what the tool works on
         * @param state   where the call stands
         * @param summary a one-line result
         * @param output  the output lines
         * @param diff    whether the output is a diff
         * @throws NullPointerException if a component or an output line is {@code null}
         */
        public ToolCall {
            Objects.requireNonNull(tool, "tool");
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(summary, "summary");
            output = List.copyOf(output);
        }

        /**
         * Returns this call in another state with its result.
         *
         * @param newState   the new state; must not be {@code null}
         * @param newSummary the one-line result; must not be {@code null}
         * @param newOutput  the output lines; must not be {@code null}
         * @return a new block with the same tool, target and diff flag; never {@code null}
         */
        @Contract(value = "_, _, _ -> new", pure = true)
        @NotNull
        public ToolCall finished(@NotNull final ToolState newState, @NotNull final String newSummary,
                                 @NotNull final List<String> newOutput) {
            return new ToolCall(this.tool, this.target, newState, newSummary, newOutput, this.diff);
        }
    }

    /**
     * The assistant's todo list after a change.
     *
     * @param items the todos in order; never {@code null}
     */
    record TodoList(@NotNull @Unmodifiable List<TodoItem> items) implements Entry {

        /**
         * Creates the block and copies the items.
         *
         * @param items the todos in order
         * @throws NullPointerException if {@code items} or an item is {@code null}
         */
        public TodoList {
            items = List.copyOf(items);
        }
    }

    /**
     * The line that closes a run the assistant finished on its own.
     *
     * @param verb       the run's verb in the past tense, such as {@code Cogitated}; never {@code null}
     * @param elapsed    how long the run took; never {@code null}
     * @param finishedAt the local time the run ended; never {@code null}
     */
    record TurnSummary(@NotNull String verb, @NotNull Duration elapsed, @NotNull LocalTime finishedAt)
            implements Entry {

        /**
         * Validates the components.
         *
         * @param verb       the run's verb in the past tense
         * @param elapsed    how long the run took
         * @param finishedAt the local time the run ended
         * @throws NullPointerException if a component is {@code null}
         */
        public TurnSummary {
            Objects.requireNonNull(verb, "verb");
            Objects.requireNonNull(elapsed, "elapsed");
            Objects.requireNonNull(finishedAt, "finishedAt");
        }
    }

    /**
     * A short line from the application.
     *
     * @param text the line; never {@code null}
     * @param kind how it is colored; never {@code null}
     */
    record Notice(@NotNull String text, @NotNull Kind kind) implements Entry {

        /**
         * Creates the block.
         *
         * @param text the line
         * @param kind how it is colored
         * @throws NullPointerException if {@code text} or {@code kind} is {@code null}
         */
        public Notice {
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(kind, "kind");
        }

        /**
         * How a notice is colored.
         */
        public enum Kind {

            /** Neutral information, drawn dimmed. */
            INFO,

            /** A success, drawn in the theme's success color. */
            SUCCESS,

            /** A failure, drawn in the theme's error color. */
            ERROR
        }
    }
}
