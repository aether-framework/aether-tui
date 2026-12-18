package de.splatgames.aether.tui.examples.assistant.transcript;

/**
 * Where a tool call in the transcript stands.
 *
 * <p>The transcript colors the bullet of a tool call by its state, so a waiting call, a finished
 * one and a refused one can be told apart at a glance.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>An enum; immutable and safe to share.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public enum ToolState {

    /** The call waits for the user to allow or refuse it. */
    AWAITING_PERMISSION,

    /** The call runs. */
    RUNNING,

    /** The call finished and produced its output. */
    SUCCEEDED,

    /** The call ran and failed; its output describes the failure. */
    FAILED,

    /** The user refused the call, or the run was interrupted before it ran. */
    REJECTED
}
