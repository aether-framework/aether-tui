/**
 * Implementation of the terminal API that is not part of the public API of Aether TUI.
 *
 * <p>The types here select and open the platform backend behind
 * {@link de.splatgames.aether.tui.terminal.Terminal#open()}. The native bindings for POSIX
 * systems live in the {@code posix} sub-package, the Windows console bindings in the
 * {@code windows} sub-package. Nothing in this package is covered by any
 * compatibility promise; it may change or disappear in any release.</p>
 *
 * <h2>Contents</h2>
 * <ul>
 *   <li>{@link de.splatgames.aether.tui.terminal.internal.TerminalProviders} - maps
 *       {@code os.name} and {@code os.arch} to a backend and opens the system terminal.</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see de.splatgames.aether.tui.terminal.Terminal
 * @since 0.1.0
 */
@ApiStatus.Internal
package de.splatgames.aether.tui.terminal.internal;

import org.jetbrains.annotations.ApiStatus;
