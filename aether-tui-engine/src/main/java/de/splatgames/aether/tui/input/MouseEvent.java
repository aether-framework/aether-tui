package de.splatgames.aether.tui.input;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.util.Objects;

/**
 * A mouse action at a cell of the terminal: a button press or release, a drag, a movement without
 * a button, or a wheel step.
 *
 * <p>Terminals report the mouse only after a program asks for it, and {@link InputDecoder}
 * understands the SGR encoding ({@code CSI < Cb ; Cx ; Cy M} and {@code ... m}), the only mouse
 * encoding without a coordinate limit. Positions are zero-based cells: {@code x} is the column
 * counted from the left edge, {@code y} the row counted from the top edge, the same coordinate
 * system as the render layer's {@code Position}.</p>
 *
 * <h2>Actions and Buttons - Quick Reference</h2>
 * <ul>
 *   <li>{@link Action#PRESS} - a button went down; {@code button} is {@code LEFT},
 *       {@code MIDDLE} or {@code RIGHT}.</li>
 *   <li>{@link Action#RELEASE} - a button went up; any {@code button}, including
 *       {@link Button#NONE} when the terminal does not say which button was released.</li>
 *   <li>{@link Action#DRAG} - the mouse moved while a button was held; {@code button} is not
 *       {@code NONE}.</li>
 *   <li>{@link Action#MOVE} - the mouse moved with no button held; {@code button} is
 *       {@code NONE}. Views use it to derive hover. Terminals report it only in any-event
 *       tracking mode.</li>
 *   <li>{@link Action#SCROLL_UP}, {@link Action#SCROLL_DOWN}, {@link Action#SCROLL_LEFT},
 *       {@link Action#SCROLL_RIGHT} - one wheel step; {@code button} is {@code NONE}. Wheels
 *       have no release event.</li>
 * </ul>
 *
 * <h2>Coordinates Are Not Clamped</h2>
 * <p>A drag that leaves the terminal window can report positions beyond the visible grid.
 * Consumers check bounds against their own screen size before indexing.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; freely shareable between threads.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * static int hoveredRow = -1;
 *
 * static void onMouse(MouseEvent mouse, int listTop, int listHeight) {
 *     int row = mouse.y() - listTop;
 *     boolean inside = row >= 0 && row < listHeight;
 *     switch (mouse.action()) {
 *         case MOVE -> hoveredRow = inside ? row : -1;
 *         case PRESS -> {
 *             if (inside && mouse.button() == MouseEvent.Button.LEFT) {
 *                 System.out.println("select row " + row);
 *             }
 *         }
 *         case SCROLL_UP -> System.out.println("scroll up");
 *         case SCROLL_DOWN -> System.out.println("scroll down");
 *         case RELEASE, DRAG, SCROLL_LEFT, SCROLL_RIGHT -> { }
 *     }
 * }
 * }</pre>
 *
 * @param action    what happened; must not be {@code null}
 * @param button    the button involved; must not be {@code null}, and must fit the action
 * @param x         the zero-based column; must not be negative
 * @param y         the zero-based row; must not be negative
 * @param modifiers the modifiers held; must not be {@code null}
 * @author Erik Pförtner
 * @see InputDecoder
 * @since 0.1.0
 */
public record MouseEvent(@NotNull Action action,
                         @NotNull Button button,
                         @Range(from = 0, to = Integer.MAX_VALUE) int x,
                         @Range(from = 0, to = Integer.MAX_VALUE) int y,
                         @NotNull Modifiers modifiers)
        implements InputEvent {

    /**
     * Validates the components.
     *
     * <p>The checks run in this order: {@code null} components, negative coordinates, then the
     * combination of action and button.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * MouseEvent click = new MouseEvent(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, 4, 2, Modifiers.NONE);
     * }</pre>
     *
     * @param action    what happened; must not be {@code null}
     * @param button    the button involved; must not be {@code null}
     * @param x         the zero-based column; must not be negative
     * @param y         the zero-based row; must not be negative
     * @param modifiers the modifiers held; must not be {@code null}
     * @throws NullPointerException     if {@code action}, {@code button} or {@code modifiers} is
     *                                  {@code null}; the message names the component
     * @throws IllegalArgumentException if {@code x} or {@code y} is negative; if the action is
     *                                  {@code PRESS} or {@code DRAG} and the button is
     *                                  {@code NONE}; or if the action is {@code MOVE} or a
     *                                  {@code SCROLL_*} action and the button is not
     *                                  {@code NONE}
     */
    public MouseEvent {
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(button, "button");
        Objects.requireNonNull(modifiers, "modifiers");
        if (x < 0) {
            throw new IllegalArgumentException("x must not be negative: " + x);
        }
        if (y < 0) {
            throw new IllegalArgumentException("y must not be negative: " + y);
        }
        final boolean valid = switch (action) {
            case PRESS, DRAG -> button != Button.NONE;
            case MOVE, SCROLL_UP, SCROLL_DOWN, SCROLL_LEFT, SCROLL_RIGHT -> button == Button.NONE;
            case RELEASE -> true;
        };
        if (!valid) {
            throw new IllegalArgumentException("action " + action + " does not allow button " + button);
        }
    }

    /**
     * What a {@link MouseEvent} reports.
     *
     * <h2>Example</h2>
     * <pre>{@code
     * boolean wheel = switch (action) {
     *     case SCROLL_UP, SCROLL_DOWN, SCROLL_LEFT, SCROLL_RIGHT -> true;
     *     case PRESS, RELEASE, DRAG, MOVE -> false;
     * };
     * }</pre>
     *
     * @author Erik Pförtner
     */
    public enum Action {
        /** A button went down. */
        PRESS,
        /** A button went up. */
        RELEASE,
        /** The mouse moved while a button was held. */
        DRAG,
        /** The mouse moved with no button held. */
        MOVE,
        /** One wheel step up (away from the user). */
        SCROLL_UP,
        /** One wheel step down (towards the user). */
        SCROLL_DOWN,
        /** One horizontal wheel step to the left. */
        SCROLL_LEFT,
        /** One horizontal wheel step to the right. */
        SCROLL_RIGHT
    }

    /**
     * The button a {@link MouseEvent} refers to.
     *
     * <h2>Example</h2>
     * <pre>{@code
     * boolean contextMenu = mouse.action() == MouseEvent.Action.PRESS
     *         && mouse.button() == MouseEvent.Button.RIGHT;
     * }</pre>
     *
     * @author Erik Pförtner
     */
    public enum Button {
        /** No button: movement, wheel steps, or a release that does not name its button. */
        NONE,
        /** The primary (left) button. */
        LEFT,
        /** The middle button. */
        MIDDLE,
        /** The secondary (right) button. */
        RIGHT
    }
}
