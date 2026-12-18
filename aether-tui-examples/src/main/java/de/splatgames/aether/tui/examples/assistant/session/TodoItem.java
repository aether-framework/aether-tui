package de.splatgames.aether.tui.examples.assistant.session;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * One entry of the assistant's todo list.
 *
 * <p>The assistant writes its plan as todos before a multi-step task and ticks them off as it goes;
 * the transcript shows the list whenever it changes, and {@code /todos} shows the current state.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>An immutable value.</p>
 *
 * @param text   what is to be done; never {@code null}
 * @param status how far it is; never {@code null}
 * @author Erik Pförtner
 * @since 0.1.0
 */
public record TodoItem(@NotNull String text, @NotNull Status status) {

    /**
     * Creates a todo and checks its components.
     *
     * @param text   what is to be done
     * @param status how far it is
     * @throws NullPointerException if {@code text} or {@code status} is {@code null}
     */
    public TodoItem {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(status, "status");
    }

    /**
     * Returns this todo with another status.
     *
     * @param newStatus the status; must not be {@code null}
     * @return a new todo with the same text; never {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public TodoItem with(@NotNull final Status newStatus) {
        return new TodoItem(this.text, newStatus);
    }

    /**
     * How far a todo is.
     */
    public enum Status {

        /** Not started. */
        PENDING,

        /** Being worked on now. */
        IN_PROGRESS,

        /** Finished. */
        COMPLETED
    }
}
