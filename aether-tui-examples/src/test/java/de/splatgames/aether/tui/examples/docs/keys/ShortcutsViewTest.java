package de.splatgames.aether.tui.examples.docs.keys;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.view.Keymap;
import de.splatgames.aether.tui.view.ViewStack;
import de.splatgames.aether.tui.widgets.ListWidget;
import de.splatgames.aether.tui.widgets.TextInput;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ShortcutsViewTest {

    private static final String CTRL_N = "\u000e";
    private static final String CTRL_C = "\u0003";

    private static ProgramRun start() {
        ViewStack stack = new ViewStack();
        stack.push(new ShortcutsView());
        return ProgramRun.start(stack, 52, 6);
    }

    @Test
    void lettersTypedIntoTheFieldTriggerNothing() throws IOException {
        try (ProgramRun run = start()) {
            run.await("d: delete");
            run.type(CTRL_N + "Bake quick bread");
            assertEquals(Screens.expected("keys/shortcut-in-field.txt"), run.await("Bake quick bread"));
        }
    }

    @Test
    void theLetterWorksWhileTheListHasTheFocus() throws IOException {
        try (ProgramRun run = start()) {
            run.await("Buy milk");
            run.type("d");
            assertEquals(Screens.expected("keys/shortcut-in-list.txt"),
                    run.await(shown -> !shown.contains("Buy milk"), "no 'Buy milk'"));
        }
    }

    @Test
    void controlCQuitsFromTheField() {
        try (ProgramRun run = start()) {
            run.await("d: delete");
            run.type(CTRL_N + "abc" + CTRL_C);
            run.awaitEnd();
        }
    }

    @Test
    void theFieldNeedsDigitsSpaceAndEnterAndTheListDoesNot() {
        KeyEvent digit = new KeyEvent.CharKey('1', Modifiers.NONE);
        KeyEvent space = new KeyEvent.CharKey(' ', Modifiers.NONE);
        KeyEvent enter = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ENTER, Modifiers.NONE);
        KeyEvent escape = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.NONE);
        TextInput field = new TextInput();
        ListWidget<String> list = new ListWidget<>(task -> task);
        list.setItems(List.of("Buy milk"));
        for (KeyEvent key : List.of(digit, space)) {
            assertTrue(field.handleKey(key).isConsumed());
            assertFalse(list.handleKey(key).isConsumed());
        }
        assertFalse(field.handleKey(enter).isConsumed());
        assertFalse(list.handleKey(enter).isConsumed());
        field.onSubmit(text -> Cmd.none());
        list.onSubmit(task -> Cmd.none());
        assertTrue(field.handleKey(enter).isConsumed());
        assertTrue(list.handleKey(enter).isConsumed());
        assertFalse(field.handleKey(escape).isConsumed());
        assertFalse(list.handleKey(escape).isConsumed());
    }

    @Test
    void aKeyCanBeBoundOnce() {
        Keymap<Supplier<Cmd>> keys = new Keymap<>();
        KeyEvent d = new KeyEvent.CharKey('d', Modifiers.NONE);
        keys.bind(d, "d: delete", Cmd::none);
        IllegalArgumentException twice = assertThrows(IllegalArgumentException.class,
                () -> keys.bind(d, "d: done", Cmd::none));
        assertTrue(twice.getMessage().startsWith("already bound: CharKey["), twice.getMessage());
        assertTrue(keys.unbind(d));
        assertTrue(keys.find(d).isEmpty());
    }

    @Test
    void shiftIsNoModifierOfALetter() {
        Keymap<Supplier<Cmd>> keys = new Keymap<>();
        IllegalArgumentException shift = assertThrows(IllegalArgumentException.class,
                () -> keys.bind(new KeyEvent.CharKey('d', Modifiers.SHIFT), "D", Cmd::none));
        assertTrue(shift.getMessage().startsWith(
                "a printable key never carries Shift; bind the shifted character instead: "),
                shift.getMessage());
        IllegalArgumentException upper = assertThrows(IllegalArgumentException.class,
                () -> keys.bind(new KeyEvent.CharKey('N', Modifiers.CONTROL), "N", Cmd::none));
        assertTrue(upper.getMessage().startsWith("Ctrl+letter is reported as the lowercase letter: "),
                upper.getMessage());
    }
}
