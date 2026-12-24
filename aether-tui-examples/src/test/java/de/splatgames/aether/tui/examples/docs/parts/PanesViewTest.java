package de.splatgames.aether.tui.examples.docs.parts;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.view.Align;
import de.splatgames.aether.tui.view.Layout;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PanesViewTest {

    // @start region="lay-out-a-screen-test"
    @Test
    void thePanesFollowTheWindow() throws IOException {
        ViewStack stack = new ViewStack();
        stack.push(new PanesView());
        try (ProgramRun run = ProgramRun.start(stack, 45, 5)) {
            assertEquals(Screens.expected("parts/panes-wide.txt"),
                    run.await("Ada"));
            run.terminal().resize(24, 5);
            assertEquals(Screens.expected("parts/panes-narrow.txt"),
                    run.await(shown -> !shown.contains("Ada"), "one pane"));
            run.terminal().resize(24, 3);
            run.await("Window too small");
        }
    }
    // @end

    @Test
    void bothPanesTakeTheFocusIfTheViewIsOpenedLater() {
        ViewStack stack = new ViewStack();
        stack.push(new TableView(List.of()));
        assertEquals(Cmd.none(), stack.init());
        assertEquals(Cmd.none(), stack.update(new Msg.Input(new ResizeEvent(45, 5))));
        stack.push(new PanesView());
        assertFalse(peopleHaveTheFocus(stack));
        assertEquals(Cmd.none(), stack.update(new Msg.Input(
                new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.NONE))));
        assertTrue(peopleHaveTheFocus(stack));
    }

    private static boolean peopleHaveTheFocus(ViewStack stack) {
        AtomicBoolean reversed = new AtomicBoolean();
        Screens.draw(45, 5, screen -> {
            stack.render(screen);
            reversed.set(screen.get(0, 1).style().reverse());
        });
        return reversed.get();
    }

    @Test
    void anySizeCanBeDrawn() {
        for (int columns = 0; columns < 45; columns++) {
            for (int rows = 0; rows < 6; rows++) {
                assertFalse(Screens.draw(columns, rows, new PanesView()::render).isEmpty());
            }
        }
    }

    @Test
    void contentIsPlacedInARegion() {
        Region window = new Region(0, 0, 80, 24);
        assertEquals(new Region(30, 10, 20, 4), Layout.center(window, 20, 4));
        assertEquals(new Region(60, 0, 20, 4),
                Layout.place(window, 20, 4, Align.END, Align.START));
        assertEquals(new Region(0, 0, 80, 4), Layout.center(new Region(0, 0, 80, 4), 100, 9));
        assertEquals("width must not be negative: -1", assertThrows(IllegalArgumentException.class,
                () -> new Region(0, 0, -1, 3)).getMessage());
    }
}
