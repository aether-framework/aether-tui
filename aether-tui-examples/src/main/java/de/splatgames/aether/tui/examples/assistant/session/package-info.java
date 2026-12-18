/**
 * The state of an assistant session: the transcript, the model, the permission mode, the token
 * usage, the todo list and the prompt history.
 *
 * <p>A {@link de.splatgames.aether.tui.examples.assistant.session.Session} is confined to the event
 * loop thread; the values it hands out are immutable.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
package de.splatgames.aether.tui.examples.assistant.session;
