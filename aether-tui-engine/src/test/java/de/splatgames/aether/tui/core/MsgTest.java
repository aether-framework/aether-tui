package de.splatgames.aether.tui.core;

import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.ResizeEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MsgTest {

    @Test
    void inputRejectsNull() {
        NullPointerException e = assertThrows(NullPointerException.class, () -> new Msg.Input(null));
        assertEquals("event", e.getMessage());
    }

    @Test
    void inputEqualityByEvent() {
        Msg.Input a = new Msg.Input(new KeyEvent.CharKey('x', Modifiers.CONTROL));
        Msg.Input b = new Msg.Input(new KeyEvent.CharKey('x', Modifiers.CONTROL));
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, new Msg.Input(new KeyEvent.CharKey('x', Modifiers.NONE)));
        assertNotEquals(a, new Msg.Input(new ResizeEvent(80, 24)));
    }
}
