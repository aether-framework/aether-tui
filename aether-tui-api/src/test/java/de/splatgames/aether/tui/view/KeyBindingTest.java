package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class KeyBindingTest {

    @NotNull
    private static final KeyEvent CTRL_S = new KeyEvent.CharKey('s', Modifiers.CONTROL);

    @Test
    void acceptsCanonicalTriggers() {
        KeyBinding<String> upper = new KeyBinding<>(new KeyEvent.CharKey('S', Modifiers.NONE), "upper", "u");
        assertEquals(new KeyEvent.CharKey('S', Modifiers.NONE), upper.trigger());
        assertEquals("upper", upper.description());
        assertEquals("u", upper.action());
        new KeyBinding<>(CTRL_S, "save", "save");
        new KeyBinding<>(new KeyEvent.CharKey('_', Modifiers.CONTROL), "underscore", "x");
        new KeyBinding<>(new KeyEvent.CharKey('a', new Modifiers(false, true, true, false)), "alt ctrl a", "x");
        new KeyBinding<>(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.SHIFT), "back", "x");
        new KeyBinding<>(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.UP, Modifiers.CONTROL), "up", "x");
        new KeyBinding<>(new KeyEvent.FunctionKey(5, Modifiers.SHIFT), "f5", "x");
    }

    @Test
    void rejectsShiftedCharKey() {
        KeyEvent trigger = new KeyEvent.CharKey('S', Modifiers.SHIFT);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new KeyBinding<>(trigger, "save", "save"));
        assertEquals("a printable key never carries Shift; bind the shifted character instead: " + trigger,
                e.getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> new KeyBinding<>(new KeyEvent.CharKey('1', Modifiers.SHIFT), "one", "x"));
        assertThrows(IllegalArgumentException.class,
                () -> new KeyBinding<>(new KeyEvent.CharKey('s', new Modifiers(true, false, true, false)), "x", "x"));
    }

    @Test
    void rejectsUppercaseControlLetter() {
        KeyEvent trigger = new KeyEvent.CharKey('S', Modifiers.CONTROL);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new KeyBinding<>(trigger, "save", "save"));
        assertEquals("Ctrl+letter is reported as the lowercase letter: " + trigger, e.getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> new KeyBinding<>(new KeyEvent.CharKey('A', Modifiers.CONTROL), "a", "x"));
        assertThrows(IllegalArgumentException.class,
                () -> new KeyBinding<>(new KeyEvent.CharKey('Z', new Modifiers(false, true, true, false)), "z", "x"));
        new KeyBinding<>(new KeyEvent.CharKey('@', Modifiers.CONTROL), "at", "x");
        new KeyBinding<>(new KeyEvent.CharKey('[', Modifiers.CONTROL), "bracket", "x");
    }

    @Test
    void acceptsAltUppercase() {
        KeyBinding<String> binding = new KeyBinding<>(new KeyEvent.CharKey('S', Modifiers.ALT), "alt S", "x");
        assertEquals(new KeyEvent.CharKey('S', Modifiers.ALT), binding.trigger());
    }

    @Test
    void allowsEmptyDescription() {
        KeyBinding<String> hidden = new KeyBinding<>(CTRL_S, "", "save");
        assertEquals("", hidden.description());
        assertEquals("  padded ", new KeyBinding<>(CTRL_S, "  padded ", "save").description());
    }

    @Test
    void rejectsNulls() {
        NullPointerException trigger = assertThrows(NullPointerException.class,
                () -> new KeyBinding<>(null, null, null));
        assertEquals("trigger", trigger.getMessage());
        NullPointerException description = assertThrows(NullPointerException.class,
                () -> new KeyBinding<>(CTRL_S, null, null));
        assertEquals("description", description.getMessage());
        NullPointerException action = assertThrows(NullPointerException.class,
                () -> new KeyBinding<String>(CTRL_S, "save", null));
        assertEquals("action", action.getMessage());
        assertThrows(NullPointerException.class,
                () -> new KeyBinding<>(new KeyEvent.CharKey('S', Modifiers.SHIFT), "x", null));
    }
}
