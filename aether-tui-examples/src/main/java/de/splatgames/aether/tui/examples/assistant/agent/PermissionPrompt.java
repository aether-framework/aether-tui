package de.splatgames.aether.tui.examples.assistant.agent;

import de.splatgames.aether.tui.core.Cmd;
import org.jetbrains.annotations.NotNull;

/**
 * Asks the user whether a tool call may run.
 *
 * <p>The agent does not know about views. When a call needs permission it hands the request to this
 * prompt, which typically pushes a dialog onto the view stack; the dialog later reports the answer
 * through {@link AgentRunner#answer(long, PermissionDecision)}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Called on the event loop thread only.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@FunctionalInterface
public interface PermissionPrompt {

    /**
     * Starts asking for permission.
     *
     * @param request the call waiting; must not be {@code null}
     * @return the command asking produces, such as one a pushed dialog needs; never {@code null}
     */
    @NotNull
    Cmd ask(@NotNull final PermissionRequest request);
}
