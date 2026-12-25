package de.splatgames.aether.tui.examples.docs.mouse;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.input.MouseEvent.Action;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.HoverTracker;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ClickTasksTest {

    private final ClickTasks view = new ClickTasks();
    private final ViewStack views = new ViewStack();

    @Test
    void aClickSelectsAndTheButtonDeletes() throws IOException {
        views.push(view);
        try (ProgramRun run = ProgramRun.start(views, 24, 6)) {
            assertEquals(Screens.expected("mouse/start.txt"), run.await("Water"));
            run.type("\u001b[<0;3;3M\u001b[<0;3;3m");
            run.type("\u001b[<2;3;6M\u001b[<0;3;6M");
            assertEquals(Screens.expected("mouse/deleted.txt"),
                    run.await(shown -> !shown.contains("Call Ada"), "a list without Call Ada"));
            run.type("\u0003");
            run.awaitEnd();
        }
    }

    @Test
    void theListReactsToClicksAndTheWheel() {
        views.push(new ClickList());
        try (ProgramRun run = ProgramRun.start(views, 28, 5)) {
            run.await("Selected: Buy milk");
            run.type("\u001b[<0;3;2M\u001b[<0;3;2m");
            run.await("Selected: Call Ada");
            run.type("\u001b[<65;3;2M");
            run.await("Selected: Water the plants");
            run.type("\u001b[<64;3;2M");
            run.await("Selected: Call Ada");
            run.type("\u0003");
            run.awaitEnd();
        }
    }

    /** Without movement, the first click after the button only ends the highlight. */
    @Test
    void withoutMovementTheTrackerTakesTheNextClick() {
        HoverTracker hover = new HoverTracker();
        Button button = new Button("[ Delete ]", Cmd::none);
        hover.register(button);
        Screens.draw(24, 1, screen -> button.render(screen, 0, 0, Theme.dark()));
        MouseEvent onButton = new MouseEvent(Action.PRESS, MouseEvent.Button.LEFT, 1, 0, Modifiers.NONE);
        MouseEvent elsewhere = new MouseEvent(Action.PRESS, MouseEvent.Button.LEFT, 1, 3, Modifiers.NONE);
        assertInstanceOf(DispatchResult.Consumed.class, hover.handle(onButton));
        assertInstanceOf(DispatchResult.Consumed.class, hover.handle(elsewhere));
        assertEquals(DispatchResult.ignored(), hover.handle(elsewhere));
    }

    @Test
    void theMouseIsTurnedOnAndOff() {
        views.push(view);
        try (ProgramRun run = ProgramRun.start(views, 24, 6)) {
            run.await("Water");
            run.type("\u0003");
            run.awaitEnd();
            assertTrue(run.terminal().written().contains("\u001b[?1003h"));
            assertTrue(run.terminal().written().contains("\u001b[?1003l"));
        }
    }

    @Test
    void aClickMovesTheFocusAndTheButtonIsHighlighted() {
        views.push(view);
        var _ = views.init();
        var _ = views.update(new Msg.Input(new ResizeEvent(24, 6)));
        Screens.draw(24, 6, screen -> {
            views.render(screen);
            assertFalse(view.isListFocused());
            var _ = mouse(Action.PRESS, MouseEvent.Button.LEFT, 2, 2);
            assertTrue(view.isListFocused());
            assertFalse(reverse(screen));
            var _ = mouse(Action.MOVE, MouseEvent.Button.NONE, 3, 5);
            assertTrue(reverse(screen));
            var _ = mouse(Action.MOVE, MouseEvent.Button.NONE, 60000, 60000);
            assertFalse(reverse(screen));
        });
    }

    private Cmd mouse(Action action, MouseEvent.Button button, int x, int y) {
        return views.update(new Msg.Input(new MouseEvent(action, button, x, y, Modifiers.NONE)));
    }

    private boolean reverse(ScreenBuffer screen) {
        screen.clear();
        views.render(screen);
        return screen.get(0, 5).style().reverse();
    }
}
