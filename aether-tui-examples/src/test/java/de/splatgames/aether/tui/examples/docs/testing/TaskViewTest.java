package de.splatgames.aether.tui.examples.docs.testing;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.ColorDepth;
import de.splatgames.aether.tui.terminal.TerminalCapabilities;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TaskViewTest {

    // @start region="test-a-view-key"
    private final ViewStack stack = new ViewStack();

    @Test
    void spaceMarksTheSelectedTaskAsDone() {
        stack.push(new TaskView(List::of));
        Cmd _ = stack.init();
        send(new Msg.Input(new ResizeEvent(24, 3)));
        send(new TaskView.Loaded(List.of("Buy milk", "Call Ada")));

        send(key(SpecialKeyType.DOWN));
        send(key(' ', Modifiers.NONE));

        assertEquals("""
                [ ] Buy milk
                [x] Call Ada
                Space: done
                """, Screens.draw(24, 3, stack::render));
    }

    private void send(Msg msg) {
        Cmd _ = stack.update(msg);
    }

    private static Msg key(char letter, Modifiers modifiers) {
        return new Msg.Input(new KeyEvent.CharKey(letter, modifiers));
    }

    private static Msg key(SpecialKeyType type) {
        return new Msg.Input(new KeyEvent.SpecialKey(type, Modifiers.NONE));
    }
    // @end

    // @start region="test-a-view-effects"
    @Test
    void controlCQuits() {
        stack.push(new TaskView(List::of));
        Cmd _ = stack.init();

        Cmd effect = stack.update(key('c', Modifiers.CONTROL));

        assertInstanceOf(Cmd.Quit.class, effect);
    }

    @Test
    void showsWhyTheTasksAreMissing() {
        stack.push(new TaskView(() -> {
            throw new IOException("no such file");
        }));

        Cmd.Run<?> load = assertInstanceOf(Cmd.Run.class, stack.init());
        send(resultOf(load));

        String screen = Screens.draw(80, 3, stack::render);
        assertTrue(screen.contains("Cannot load the tasks"), screen);
    }

    private static <T> Msg resultOf(Cmd.Run<T> run) {
        try {
            return run.onSuccess().apply(run.work().call());
        } catch (Exception e) {
            return run.onFailure().apply(e);
        }
    }
    // @end

    @Test
    void theWorkDeliversTheTitles() {
        stack.push(new TaskView(() -> List.of("Buy milk")));
        Cmd.Run<?> load = assertInstanceOf(Cmd.Run.class, stack.init());
        send(resultOf(load));
        assertEquals("[ ] Buy milk\nSpace: done\n", Screens.draw(24, 2, stack::render));
    }

    // @start region="test-a-view-small"
    @Test
    void cutsLongTitlesInASmallWindow() {
        stack.push(new TaskView(List::of));
        Cmd _ = stack.init();
        send(new TaskView.Loaded(List.of("Water the plants")));

        assertEquals("""
                [ ] Water
                Space: do
                """, Screens.draw(9, 2, stack::render));
        assertEquals("\n", Screens.draw(0, 0, stack::render));
    }
    // @end

    // @start region="test-a-view-style"
    @Test
    void theStatusUsesTheColorsOfTheTheme() {
        TaskView view = new TaskView(List::of);
        Theme theme = Theme.light();
        var context = new AetherContext(
                new TerminalCapabilities(ColorDepth.TRUE_COLOR), theme);
        ScreenBuffer screen = new ScreenBuffer(24, 3);

        context.run(() -> view.render(screen));

        assertEquals(theme.baseStyle(), screen.get(0, 2).style());
    }
    // @end

    @Test
    void renderNeedsAContext() {
        TaskView view = new TaskView(List::of);
        ScreenBuffer screen = new ScreenBuffer(24, 3);
        var thrown = assertThrows(IllegalStateException.class, () -> view.render(screen));
        assertEquals("no AetherContext is bound to the current thread", thrown.getMessage());
    }
}
