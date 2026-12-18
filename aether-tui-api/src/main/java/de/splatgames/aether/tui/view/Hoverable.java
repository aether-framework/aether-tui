package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.input.MouseEvent;
import org.jetbrains.annotations.NotNull;

/**
 * A component that reacts to the mouse pointer: it highlights while hovered and gives feedback
 * when clicked.
 *
 * <p>A hoverable component is registered with its view's {@link HoverTracker}. The view hands
 * mouse events to the tracker, which hit-tests the targets with {@link #contains(int, int)} and
 * calls {@link #onHoverEnter()}, {@link #onHoverExit()} and {@link #onClick(MouseEvent)}. The
 * callbacks change the component's own state, which its render code reads; they are not an
 * effect engine. A callback that needs time - a click flash that ends after a moment - returns a
 * {@link Cmd#tick} whose message the view handles later.</p>
 *
 * <p>Mouse events only arrive while the view asks for them: its {@link View#mouseMode()} must be
 * {@link de.splatgames.aether.tui.core.MouseMode#ALL_MOTION} for hover, or at least
 * {@link de.splatgames.aether.tui.core.MouseMode#BUTTONS} for clicks alone.</p>
 *
 * <h2>Callbacks</h2>
 * <ul>
 *   <li>{@link #contains(int, int)} - the hit test, in zero-based screen cells;</li>
 *   <li>{@link #onHoverEnter()}, {@link #onHoverExit()} - the pointer entered or left the
 *       component;</li>
 *   <li>{@link #onClick(MouseEvent)} - a button was pressed over the component.</li>
 * </ul>
 * <p>The callbacks return non-null commands; the tracker reports {@code null} as a
 * {@link NullPointerException} naming the callback. They must not change the tracker that calls
 * them; the tracker throws {@link IllegalStateException} if they try.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Called only by a {@link HoverTracker}, and therefore only on the thread that uses the
 * tracker - in an application the event loop thread.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * record FlashEnded(Instant at) implements Msg { }
 *
 * final class SaveButton implements Hoverable {
 *     Region bounds = new Region(0, 0, 0, 0);   // updated by the view's layout
 *     boolean hovered;
 *     boolean flashing;
 *
 *     @Override
 *     public boolean contains(int x, int y) {
 *         return bounds.contains(x, y);
 *     }
 *
 *     @Override
 *     public Cmd onHoverEnter() {
 *         hovered = true;
 *         return Cmd.none();
 *     }
 *
 *     @Override
 *     public Cmd onHoverExit() {
 *         hovered = false;
 *         return Cmd.none();
 *     }
 *
 *     @Override
 *     public Cmd onClick(MouseEvent event) {
 *         if (event.button() != MouseEvent.Button.LEFT) {
 *             return Cmd.none();
 *         }
 *         flashing = true;
 *         return Cmd.tick(Duration.ofMillis(150), FlashEnded::new);   // the view clears flashing
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see HoverTracker
 * @see Region
 * @since 0.1.0
 */
public interface Hoverable {

    /**
     * Returns whether a screen cell belongs to this component.
     *
     * <p>Coordinates are zero-based screen cells, the coordinates of a {@link MouseEvent}. The
     * tracker never passes negative values, but a drag outside the window can pass values beyond
     * the screen; they simply lie outside. The typical implementation is
     * {@link Region#contains(int, int)} of the region the component was laid out at, computed
     * from the same state and size as its rendering. The method must not change state.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public boolean contains(int x, int y) {
     *     return bounds.contains(x, y);
     * }
     * }</pre>
     *
     * @param x the zero-based column; any value
     * @param y the zero-based row; any value
     * @return {@code true} if the cell is part of this component
     */
    boolean contains(final int x, final int y);

    /**
     * Called when the pointer has moved onto this component.
     *
     * <p>The default does nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onHoverEnter() {
     *     hovered = true;
     *     return Cmd.none();
     * }
     * }</pre>
     *
     * @return the command the hover causes; must not be {@code null}
     */
    @NotNull
    default Cmd onHoverEnter() {
        return Cmd.none();
    }

    /**
     * Called when the pointer has left this component, or the tracker stops tracking it.
     *
     * <p>During the call the component is still the tracker's
     * {@linkplain HoverTracker#hovered() hovered} target. The default does nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onHoverExit() {
     *     hovered = false;
     *     return Cmd.none();
     * }
     * }</pre>
     *
     * @return the command the exit causes; must not be {@code null}
     */
    @NotNull
    default Cmd onHoverExit() {
        return Cmd.none();
    }

    /**
     * Called when a mouse button was pressed over this component.
     *
     * <p>A click is the press, with any button; check {@link MouseEvent#button()} to react to one
     * button only. The release is not a click, because some terminals report releases without the
     * button. When the pointer was not yet hovering this component, {@link #onHoverEnter()} runs
     * right before. The default does nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onClick(MouseEvent event) {
     *     flashing = true;
     *     return Cmd.tick(Duration.ofMillis(150), FlashEnded::new);
     * }
     * }</pre>
     *
     * @param event the press event; never {@code null}
     * @return the command the click causes; must not be {@code null}
     */
    @NotNull
    default Cmd onClick(@NotNull final MouseEvent event) {
        return Cmd.none();
    }
}
