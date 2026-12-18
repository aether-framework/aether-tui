package de.splatgames.aether.tui.input;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests {@link KeyEvent} and its three records: the code point range of {@link KeyEvent.CharKey},
 * the {@code null} checks, the lower bound of {@link KeyEvent.FunctionKey}, the declaration order
 * of {@link KeyEvent.SpecialKeyType}, and that {@link InputEvent} can be switched over exhaustively.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class KeyEventTest {

    @Test
    void charKeyAcceptsPrintableScalarValues() {
        assertEquals(0x20, new KeyEvent.CharKey(0x20, Modifiers.NONE).codePoint());
        assertEquals('a', new KeyEvent.CharKey('a', Modifiers.CONTROL).codePoint());
        assertEquals(0x7E, new KeyEvent.CharKey(0x7E, Modifiers.NONE).codePoint());
        assertEquals(0xA0, new KeyEvent.CharKey(0xA0, Modifiers.NONE).codePoint());
        assertEquals(0xD7FF, new KeyEvent.CharKey(0xD7FF, Modifiers.NONE).codePoint());
        assertEquals(0xE000, new KeyEvent.CharKey(0xE000, Modifiers.NONE).codePoint());
        assertEquals(0xFFFD, new KeyEvent.CharKey(0xFFFD, Modifiers.NONE).codePoint());
        assertEquals(0xFFFF, new KeyEvent.CharKey(0xFFFF, Modifiers.NONE).codePoint());
        assertEquals(0x10FFFF, new KeyEvent.CharKey(0x10FFFF, Modifiers.NONE).codePoint());
    }

    @Test
    void charKeyRejectsControlsSurrogatesAndOutOfRange() {
        int[] rejected = {-1, 0x00, 0x1B, 0x1F, 0x7F, 0x80, 0x85, 0x9F, 0xD800, 0xDFFF, 0x110000,
                Integer.MIN_VALUE, Integer.MAX_VALUE};
        for (int codePoint : rejected) {
            assertThrows(IllegalArgumentException.class, () -> new KeyEvent.CharKey(codePoint, Modifiers.NONE),
                    "codePoint " + Integer.toHexString(codePoint));
        }
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new KeyEvent.CharKey(0x1B, Modifiers.NONE));
        assertEquals("codePoint is not a printable scalar value: U+001B", e.getMessage());
    }

    @Test
    void charKeyNullModifiersRejected() {
        NullPointerException e = assertThrows(NullPointerException.class, () -> new KeyEvent.CharKey('a', null));
        assertEquals("modifiers", e.getMessage());
    }

    @Test
    void specialKeyNullsRejected() {
        NullPointerException type = assertThrows(NullPointerException.class,
                () -> new KeyEvent.SpecialKey(null, Modifiers.NONE));
        assertEquals("type", type.getMessage());
        NullPointerException modifiers = assertThrows(NullPointerException.class,
                () -> new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.UP, null));
        assertEquals("modifiers", modifiers.getMessage());
    }

    @Test
    void functionKeyRejectsZeroAndNegative() {
        IllegalArgumentException zero = assertThrows(IllegalArgumentException.class,
                () -> new KeyEvent.FunctionKey(0, Modifiers.NONE));
        assertEquals("number must be at least 1: 0", zero.getMessage());
        assertThrows(IllegalArgumentException.class, () -> new KeyEvent.FunctionKey(-1, Modifiers.NONE));
        assertEquals(1, new KeyEvent.FunctionKey(1, Modifiers.NONE).number());
        assertEquals(20, new KeyEvent.FunctionKey(20, Modifiers.NONE).number());
        NullPointerException e = assertThrows(NullPointerException.class, () -> new KeyEvent.FunctionKey(1, null));
        assertEquals("modifiers", e.getMessage());
    }

    @Test
    void specialKeyTypeDeclarationOrder() {
        assertArrayEquals(new KeyEvent.SpecialKeyType[] {
                KeyEvent.SpecialKeyType.ENTER, KeyEvent.SpecialKeyType.TAB, KeyEvent.SpecialKeyType.BACKSPACE,
                KeyEvent.SpecialKeyType.ESCAPE, KeyEvent.SpecialKeyType.UP, KeyEvent.SpecialKeyType.DOWN,
                KeyEvent.SpecialKeyType.LEFT, KeyEvent.SpecialKeyType.RIGHT, KeyEvent.SpecialKeyType.HOME,
                KeyEvent.SpecialKeyType.END, KeyEvent.SpecialKeyType.PAGE_UP, KeyEvent.SpecialKeyType.PAGE_DOWN,
                KeyEvent.SpecialKeyType.INSERT, KeyEvent.SpecialKeyType.DELETE
        }, KeyEvent.SpecialKeyType.values());
    }

    @Test
    void exhaustiveSwitchCompiles() {
        assertEquals("char a", describe(new KeyEvent.CharKey('a', Modifiers.NONE)));
        assertEquals("special UP", describe(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.UP, Modifiers.NONE)));
        assertEquals("function 5", describe(new KeyEvent.FunctionKey(5, Modifiers.SHIFT)));
        assertEquals("mouse PRESS", describe(
                new MouseEvent(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, 0, 0, Modifiers.NONE)));
        assertEquals("paste x", describe(new PasteEvent("x")));
        assertEquals("resize 80x24", describe(new ResizeEvent(80, 24)));
    }

    @NotNull
    private static String describe(@NotNull final InputEvent event) {
        return switch (event) {
            case KeyEvent.CharKey(int codePoint, Modifiers modifiers) -> "char " + Character.toString(codePoint);
            case KeyEvent.SpecialKey(KeyEvent.SpecialKeyType type, Modifiers modifiers) -> "special " + type;
            case KeyEvent.FunctionKey(int number, Modifiers modifiers) -> "function " + number;
            case MouseEvent(MouseEvent.Action action, MouseEvent.Button button, int x, int y, Modifiers modifiers) ->
                    "mouse " + action;
            case PasteEvent(String text) -> "paste " + text;
            case ResizeEvent(int columns, int rows) -> "resize " + columns + "x" + rows;
        };
    }
}
