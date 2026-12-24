package de.splatgames.aether.tui.examples.docs.parts;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.view.Focusable;
import de.splatgames.aether.tui.widgets.ListWidget;
import de.splatgames.aether.tui.widgets.Spinner;
import de.splatgames.aether.tui.widgets.TabBar;
import de.splatgames.aether.tui.widgets.Table;
import de.splatgames.aether.tui.widgets.TextInput;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType.BACKSPACE;
import static de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType.DELETE;
import static de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType.DOWN;
import static de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType.END;
import static de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType.ENTER;
import static de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType.HOME;
import static de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType.LEFT;
import static de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType.PAGE_DOWN;
import static de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType.PAGE_UP;
import static de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType.RIGHT;
import static de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType.UP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Asks every widget which keys it consumes, for the reference of the widgets. */
final class WidgetKeysTest {

    private static Set<SpecialKeyType> consumed(Focusable widget, Modifiers modifiers) {
        Set<SpecialKeyType> result = EnumSet.noneOf(SpecialKeyType.class);
        for (SpecialKeyType type : SpecialKeyType.values()) {
            if (widget.handleKey(new KeyEvent.SpecialKey(type, modifiers)).isConsumed()) {
                result.add(type);
            }
        }
        return result;
    }

    private static Set<String> letters(Focusable widget, Modifiers modifiers) {
        Set<String> result = new TreeSet<>();
        for (int letter = 'a'; letter <= 'z'; letter++) {
            if (widget.handleKey(new KeyEvent.CharKey(letter, modifiers)).isConsumed()) {
                result.add(Character.toString(letter));
            }
        }
        return result;
    }

    @Test
    void textInput() {
        TextInput field = new TextInput();
        assertEquals(EnumSet.of(BACKSPACE, DELETE, LEFT, RIGHT, HOME, END), consumed(field, Modifiers.NONE));
        assertEquals(EnumSet.of(BACKSPACE, LEFT, RIGHT), consumed(field, Modifiers.CONTROL));
        assertEquals(EnumSet.of(BACKSPACE, LEFT, RIGHT), consumed(field, Modifiers.ALT));
        assertTrue(consumed(field, Modifiers.SHIFT).isEmpty());
        assertEquals(26, letters(field, Modifiers.NONE).size());
        assertEquals(Set.of("a", "e", "k", "u", "w"), letters(field, Modifiers.CONTROL));
        assertTrue(letters(field, Modifiers.ALT).isEmpty());
        assertTrue(field.handlePaste(new PasteEvent("text")).isConsumed());
        field.onSubmit(text -> Cmd.none());
        assertTrue(consumed(field, Modifiers.NONE).contains(ENTER));
        assertFalse(field.handleKey(new KeyEvent.FunctionKey(1, Modifiers.NONE)).isConsumed());
    }

    @Test
    void listAndTable() {
        Set<SpecialKeyType> navigation = EnumSet.of(UP, DOWN, HOME, END, PAGE_UP, PAGE_DOWN);
        ListWidget<String> list = new ListWidget<>(row -> row);
        Table<String> table = new Table<>(List.of(
                new Table.Column<>("Task", Table.ColumnWidth.fill(1), row -> row)));
        for (Focusable widget : List.of(list, table)) {
            assertEquals(navigation, consumed(widget, Modifiers.NONE));
            assertTrue(consumed(widget, Modifiers.CONTROL).isEmpty());
            assertTrue(letters(widget, Modifiers.NONE).isEmpty());
            assertFalse(widget.handlePaste(new PasteEvent("text")).isConsumed());
        }
        list.onSubmit(row -> Cmd.none());
        table.onSubmit(row -> Cmd.none());
        assertEquals(navigation, consumed(list, Modifiers.NONE));
        list.setItems(List.of("a"));
        table.setRows(List.of("a"));
        assertTrue(consumed(list, Modifiers.NONE).contains(ENTER));
        assertTrue(consumed(table, Modifiers.NONE).contains(ENTER));
    }

    @Test
    void tabBarAndSpinner() {
        assertEquals(EnumSet.of(LEFT, RIGHT, HOME, END), consumed(new TabBar(), Modifiers.NONE));
        assertTrue(consumed(new TabBar(), Modifiers.CONTROL).isEmpty());
        assertTrue(letters(new TabBar(), Modifiers.NONE).isEmpty());
        assertFalse(Focusable.class.isAssignableFrom(Spinner.class));
    }

    @Test
    void wordsInATextField() {
        TextInput field = new TextInput();
        field.setText("Buy some milk");
        assertTrue(field.handleKey(new KeyEvent.CharKey('w', Modifiers.CONTROL)).isConsumed());
        assertEquals("Buy some ", field.text());
        assertTrue(field.handleKey(new KeyEvent.SpecialKey(BACKSPACE, Modifiers.CONTROL)).isConsumed());
        assertEquals("Buy some", field.text());
        assertTrue(field.handleKey(new KeyEvent.SpecialKey(BACKSPACE, Modifiers.ALT)).isConsumed());
        assertEquals("Buy ", field.text());
        assertTrue(field.handleKey(new KeyEvent.CharKey('u', Modifiers.CONTROL)).isConsumed());
        assertEquals("", field.text());
    }
}
