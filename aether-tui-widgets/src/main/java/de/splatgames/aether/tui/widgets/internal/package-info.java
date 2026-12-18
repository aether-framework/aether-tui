/**
 * Implementation details of the widgets that are not part of the public API of Aether TUI.
 *
 * <p>The types here hold the text and row arithmetic the widgets share: segmenting a line into
 * grapheme clusters and mapping between string indices and display columns with the same rules the
 * screen buffer draws with, drawing a line cut at a column budget, and moving a row selection inside
 * a sticky window of visible rows. Nothing in this package is covered by any compatibility promise;
 * it may change or disappear in any release without notice.</p>
 *
 * <h2>Contents</h2>
 * <ul>
 *   <li>{@link de.splatgames.aether.tui.widgets.internal.GraphemeLine} - the cluster and column
 *       index of one line of text, and the sanitizing that makes arbitrary input fit a single
 *       line;</li>
 *   <li>{@link de.splatgames.aether.tui.widgets.internal.ClippedText} - drawing one line of text cut
 *       at a column budget without splitting a wide character;</li>
 *   <li>{@link de.splatgames.aether.tui.widgets.internal.RowNavigation} - selection movement by
 *       navigation key and the sticky window of visible rows.</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see de.splatgames.aether.tui.widgets.TextInput
 * @see de.splatgames.aether.tui.widgets.ListWidget
 * @see de.splatgames.aether.tui.widgets.Table
 * @since 0.1.0
 */
@ApiStatus.Internal
package de.splatgames.aether.tui.widgets.internal;

import org.jetbrains.annotations.ApiStatus;
