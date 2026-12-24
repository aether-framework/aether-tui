package de.splatgames.aether.tui.examples.docs.tutorial.part1;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.widgets.ListWidget;

// @start region="tutorial-1-view-keys"
public final class TaskView implements View {

    static final KeyEvent CTRL_C = new KeyEvent.CharKey('c', Modifiers.CONTROL);
    private static final KeyEvent Q = new KeyEvent.CharKey('q', Modifiers.NONE);
    private static final KeyEvent SPACE = new KeyEvent.CharKey(' ', Modifiers.NONE);

    private final TaskList tasks;
    private final ListWidget<Task> list = new ListWidget<>(Task::line);

    public TaskView(TaskList tasks) {
        this.tasks = tasks;
        list.setItems(tasks.all());
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(KeyEvent key) when key.equals(Q) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(KeyEvent key) when key.equals(SPACE) -> {
                toggle();
                yield DispatchResult.consumed();
            }
            case Msg.Input(KeyEvent key) -> list.handleKey(key);
            default -> DispatchResult.ignored();
        };
    }

    private void toggle() {
        list.selectedIndex().ifPresent(tasks::toggle);
        list.setItems(tasks.all());
    }
// @end

    // @start region="tutorial-1-view-render"
    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        Style style = theme.baseStyle();
        int width = screen.width();
        int height = screen.height();
        screen.fill(0, 0, width, height, new Cell(" ", style));
        screen.putString(0, 0, "Tasks", style.withBold(true));
        list.render(screen, new Region(0, 1, width, Math.max(0, height - 2)), theme);
        screen.putString(0, height - 1, "Space: done  q: quit", style.withDim(true));
    }
    // @end
}
