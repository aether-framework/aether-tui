package de.splatgames.aether.tui.examples.docs.keys;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.ViewStack;
import de.splatgames.aether.tui.widgets.TextInput;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FormViewTest {

    private static final String F2 = "\u001bOQ";
    private static final String SHIFT_TAB = "\u001b[Z";
    private static final String CTRL_C = "\u0003";

    private static ProgramRun start() {
        ViewStack stack = new ViewStack();
        stack.push(new FormView());
        return ProgramRun.start(stack, 32, 5);
    }

    @Test
    void tabMovesToTheNextField() throws IOException {
        try (ProgramRun run = start()) {
            run.await("> Title");
            run.type("Buy milk");
            assertEquals(Screens.expected("keys/form-title.txt"), run.await("Buy milk"));
            run.type("\tAda");
            assertEquals(Screens.expected("keys/form-person.txt"), run.await("Ada"));
            run.type("\t");
            run.await("> Title");
            run.type(SHIFT_TAB);
            run.await("> Person");
        }
    }

    @Test
    void aHiddenFieldGivesTheFocusAway() {
        try (ProgramRun run = start()) {
            run.type(F2 + "whole");
            run.await("> Note   whole");
            run.type(F2 + "Buy milk");
            String shown = run.await("Buy milk");
            assertTrue(shown.contains("> Title  Buy milk"), shown);
            assertFalse(shown.contains("Note"), shown);
            run.type(F2);
            run.await("> Note   whole");
            run.type(CTRL_C);
            run.awaitEnd();
        }
    }

    @Test
    void theRingRefusesAFieldTwiceAndAnUnknownOne() {
        FocusRing focus = new FocusRing();
        TextInput field = new TextInput();
        assertEquals("not a member", assertThrows(IllegalArgumentException.class,
                () -> focus.focus(field).toString()).getMessage());
        assertTrue(focus.add(field).toString().contains("None"));
        assertTrue(field.isFocused());
        assertEquals("already a member", assertThrows(IllegalArgumentException.class,
                () -> focus.add(field).toString()).getMessage());
    }
}
