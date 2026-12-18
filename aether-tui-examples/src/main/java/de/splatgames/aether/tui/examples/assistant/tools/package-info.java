/**
 * The tools the assistant uses: real read-only file tools and simulated edit and shell tools.
 *
 * <p>Tools run on background threads and return immutable results; they never touch the session. The
 * demo never writes a file and never starts a process.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
package de.splatgames.aether.tui.examples.assistant.tools;
