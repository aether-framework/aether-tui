package de.splatgames.aether.tui.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link MouseEvent}: the validation of its compact constructor, the order in which the checks
 * run, and which buttons each action allows.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class MouseEventTest {

    @Test
    void negativeCoordinatesRejected() {
        IllegalArgumentException x = assertThrows(IllegalArgumentException.class,
                () -> new MouseEvent(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, -1, 0, Modifiers.NONE));
        assertEquals("x must not be negative: -1", x.getMessage());
        IllegalArgumentException y = assertThrows(IllegalArgumentException.class,
                () -> new MouseEvent(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, 0, -1, Modifiers.NONE));
        assertEquals("y must not be negative: -1", y.getMessage());
        MouseEvent origin = new MouseEvent(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, 0, 0, Modifiers.NONE);
        assertEquals(0, origin.x());
        assertEquals(0, origin.y());
    }

    @Test
    void nullComponentsRejected() {
        NullPointerException action = assertThrows(NullPointerException.class,
                () -> new MouseEvent(null, MouseEvent.Button.LEFT, 0, 0, Modifiers.NONE));
        assertEquals("action", action.getMessage());
        NullPointerException button = assertThrows(NullPointerException.class,
                () -> new MouseEvent(MouseEvent.Action.PRESS, null, 0, 0, Modifiers.NONE));
        assertEquals("button", button.getMessage());
        NullPointerException modifiers = assertThrows(NullPointerException.class,
                () -> new MouseEvent(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, 0, 0, null));
        assertEquals("modifiers", modifiers.getMessage());
    }

    @Test
    void checksRunInDocumentedOrder() {
        assertThrows(NullPointerException.class,
                () -> new MouseEvent(null, MouseEvent.Button.NONE, -1, -1, Modifiers.NONE));
        IllegalArgumentException coordinates = assertThrows(IllegalArgumentException.class,
                () -> new MouseEvent(MouseEvent.Action.PRESS, MouseEvent.Button.NONE, -1, 0, Modifiers.NONE));
        assertEquals("x must not be negative: -1", coordinates.getMessage());
    }

    @Test
    void pressAndDragRequireButton() {
        IllegalArgumentException press = assertThrows(IllegalArgumentException.class,
                () -> new MouseEvent(MouseEvent.Action.PRESS, MouseEvent.Button.NONE, 0, 0, Modifiers.NONE));
        assertTrue(press.getMessage().contains("PRESS") && press.getMessage().contains("NONE"), press.getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> new MouseEvent(MouseEvent.Action.DRAG, MouseEvent.Button.NONE, 0, 0, Modifiers.NONE));
        for (MouseEvent.Button button : new MouseEvent.Button[] {
                MouseEvent.Button.LEFT, MouseEvent.Button.MIDDLE, MouseEvent.Button.RIGHT}) {
            assertEquals(button, new MouseEvent(MouseEvent.Action.PRESS, button, 1, 2, Modifiers.NONE).button());
            assertEquals(button, new MouseEvent(MouseEvent.Action.DRAG, button, 1, 2, Modifiers.NONE).button());
        }
    }

    @Test
    void moveAndScrollRequireNoButton() {
        MouseEvent.Action[] actions = {MouseEvent.Action.MOVE, MouseEvent.Action.SCROLL_UP,
                MouseEvent.Action.SCROLL_DOWN, MouseEvent.Action.SCROLL_LEFT, MouseEvent.Action.SCROLL_RIGHT};
        for (MouseEvent.Action action : actions) {
            assertThrows(IllegalArgumentException.class,
                    () -> new MouseEvent(action, MouseEvent.Button.LEFT, 0, 0, Modifiers.NONE), action.name());
            assertThrows(IllegalArgumentException.class,
                    () -> new MouseEvent(action, MouseEvent.Button.RIGHT, 0, 0, Modifiers.NONE), action.name());
            assertEquals(action, new MouseEvent(action, MouseEvent.Button.NONE, 0, 0, Modifiers.NONE).action());
        }
    }

    @Test
    void releaseAcceptsAnyButton() {
        for (MouseEvent.Button button : MouseEvent.Button.values()) {
            assertEquals(button, new MouseEvent(MouseEvent.Action.RELEASE, button, 3, 4, Modifiers.SHIFT).button());
        }
    }
}
