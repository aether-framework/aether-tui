package de.splatgames.aether.tui.examples.assistant.agent;

import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.assistant.tools.ToolResult;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * The messages that drive an {@link AgentRunner}.
 *
 * <p>Every message carries the run that scheduled it. The runner starts a new run on every prompt
 * and on every interruption, so a tick or a tool result that arrives for an older run is recognized
 * and dropped.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable records. {@link ToolDone} is created on a background thread and delivered to the event
 * loop thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public sealed interface AgentMsg extends Msg {

    /**
     * Returns the run that scheduled the message.
     *
     * @return the run number
     */
    long run();

    /**
     * Reveals the next characters of the answer being streamed.
     *
     * @param run the run that scheduled the tick
     */
    record StreamTick(long run) implements AgentMsg {
    }

    /**
     * Ends a thinking step.
     *
     * @param run the run that scheduled the wait
     */
    record ThinkingDone(long run) implements AgentMsg {
    }

    /**
     * Delivers the result of a tool call that ran in the background.
     *
     * @param run    the run that started the call
     * @param result the result; never {@code null}
     */
    record ToolDone(long run, @NotNull ToolResult result) implements AgentMsg {

        /**
         * Creates the message.
         *
         * @param run    the run that started the call
         * @param result the result
         * @throws NullPointerException if {@code result} is {@code null}
         */
        public ToolDone {
            Objects.requireNonNull(result, "result");
        }
    }
}
