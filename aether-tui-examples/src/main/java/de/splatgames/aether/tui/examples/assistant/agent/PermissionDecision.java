package de.splatgames.aether.tui.examples.assistant.agent;

/**
 * The user's answer to a permission dialog.
 *
 * <h2>Thread Safety</h2>
 * <p>An enum; immutable and safe to share.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public enum PermissionDecision {

    /** Run this one call. */
    ALLOW_ONCE,

    /** Run this call and every later call of the same tool without asking. */
    ALLOW_ALWAYS,

    /** Do not run the call; the assistant stops and waits for instructions. */
    DENY
}
