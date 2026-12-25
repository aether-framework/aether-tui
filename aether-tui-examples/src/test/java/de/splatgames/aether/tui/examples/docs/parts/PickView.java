package de.splatgames.aether.tui.examples.docs.parts;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.widgets.ListWidget;

import java.util.List;

/** A list of tasks; Enter picks one. */
public final class PickView implements View {

    /** One task; the number stays the same when the list changes. */
    public record Task(int id, String title, boolean done) {
    }

    /** The tasks have been loaded again. */
    public record Loaded(List<Task> tasks) implements Msg {
    }

    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);

    // @start region="show-a-list-widget"
    private final ListWidget<Task> list = new ListWidget<>(
            task -> (task.done() ? "[x] " : "[ ] ") + task.title());
    private final FocusRing focus = new FocusRing();
    private String status = "Enter: pick";

    public PickView(List<Task> tasks) {
        list.setItems(tasks);
        list.onSubmit(task -> {
            status = "Picked: " + task.title();
            return Cmd.none();
        });
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        return focus.contains(list) ? Cmd.none() : focus.add(list);
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(MouseEvent mouse) -> list.handleMouse(mouse);
            case Msg.Input(var event) -> focus.dispatch(event);
            case Loaded(var tasks) -> DispatchResult.consumed(refresh(tasks));
            default -> DispatchResult.ignored();
        };
    }
    // @end

    // @start region="show-a-list-refresh"
    private Cmd refresh(List<Task> tasks) {
        int selected = list.selectedItem().map(Task::id).orElse(-1);
        list.setItems(tasks);
        for (int index = 0; index < tasks.size(); index++) {
            if (tasks.get(index).id() == selected) {
                list.select(index);
            }
        }
        return Cmd.none();
    }
    // @end

    @Override
    public MouseMode mouseMode() {
        return MouseMode.BUTTONS;
    }

    // @start region="show-a-list-render"
    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        int width = screen.width();
        int height = screen.height();
        screen.fill(0, 0, width, height, new Cell(" ", theme.baseStyle()));
        Region body = new Region(0, 0, width, Math.max(0, height - 1));
        list.render(screen, body, theme);
        if (list.items().isEmpty()) {
            screen.putString(0, 0, "No tasks yet", theme.baseStyle());
        }
        screen.putString(0, height - 1, status, theme.baseStyle());
    }
    // @end
}
