package de.splatgames.aether.tui.examples.docs.parts;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CheckboxTest {

    // @start region="write-your-own-widget-test"
    @Test
    void spaceChecksTheBoxAndTheTextStaysInTheRegion() {
        Checkbox box = new Checkbox("Show done tasks", checked -> Cmd.none());
        KeyEvent space = new KeyEvent.CharKey(' ', Modifiers.NONE);
        KeyEvent enter = new KeyEvent.SpecialKey(
                KeyEvent.SpecialKeyType.ENTER, Modifiers.NONE);

        assertTrue(box.handleKey(space).isConsumed());
        assertFalse(box.handleKey(enter).isConsumed());

        Region region = new Region(2, 0, 9, 1);
        String screen = Screens.draw(20, 1,
                buffer -> box.render(buffer, region, Theme.dark()));
        assertEquals("  [x] Show\n", screen);
    }
    // @end

    @Test
    void anEmptyRegionDrawsNothing() {
        Checkbox box = new Checkbox("Show names", checked -> Cmd.none());
        assertEquals("\n", Screens.draw(20, 1,
                buffer -> box.render(buffer, new Region(0, 0, 0, 1), Theme.dark())));
    }

    @Test
    void tabMovesBetweenTheBoxes() throws IOException {
        ViewStack stack = new ViewStack();
        stack.push(new OptionsView());
        try (ProgramRun run = ProgramRun.start(stack, 24, 4)) {
            run.await("[ ] Show names");
            run.type(" ");
            assertEquals(Screens.expected("parts/checkbox-first.txt"), run.await("done on"));
            run.type("\t ");
            assertEquals(Screens.expected("parts/checkbox-second.txt"), run.await("names on"));
            run.type(" ");
            run.await("names off");
            run.type("\u0003");
            run.awaitEnd();
        }
    }
}
