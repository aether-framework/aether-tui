package de.splatgames.aether.tui.examples.docs.views;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.widgets.ListWidget;

import java.util.ArrayList;
import java.util.List;

/** A task list that asks before it deletes a task. */
public final class TasksView implements View {

    /** One task; the number stays the same when the title changes. */
    public record Task(int id, String title) {
    }

    /** Another part of the program has loaded the tasks again. */
    public record Loaded(List<Task> tasks) implements Msg {
    }

    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);
    private static final KeyEvent DELETE =
            new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.DELETE, Modifiers.NONE);

    private final List<Task> tasks = new ArrayList<>(List.of(
            new Task(1, "Buy milk"), new Task(2, "Call Ada"), new Task(3, "Water the plants")));
    private final ListWidget<Task> list = new ListWidget<>(Task::title);
    private final FocusRing focus = new FocusRing();
    private ViewContext context;

    @Override
    public Cmd onEnter(ViewContext context) {
        this.context = context;
        list.setItems(tasks);
        return focus.contains(list) ? Cmd.none() : focus.add(list);
    }

    // @start region="views-and-the-stack-handle"
    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(KeyEvent key) when key.equals(DELETE) -> {
                askToDelete();
                yield DispatchResult.consumed();
            }
            case Msg.Input(var event) -> focus.dispatch(event);
            case Loaded(List<Task> loaded) -> {
                tasks.clear();
                tasks.addAll(loaded);
                list.setItems(tasks);
                yield DispatchResult.consumed();
            }
            default -> DispatchResult.ignored();
        };
    }
    // @end

    // @start region="ask-a-question-in-a-dialog-open"
    private void askToDelete() {
        list.selectedItem().ifPresent(task -> context.stack().push(
                new ConfirmView("Delete \"" + task.title() + "\"?",
                        () -> delete(task.id()))));
    }

    private Cmd delete(int id) {
        tasks.removeIf(task -> task.id() == id);
        list.setItems(tasks);
        return Cmd.none();
    }
    // @end

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        int width = screen.width();
        int height = screen.height();
        screen.fill(0, 0, width, height, new Cell(" ", theme.baseStyle()));
        list.render(screen, new Region(0, 0, width, Math.max(0, height - 1)), theme);
        screen.putString(0, height - 1, "Delete: delete  Ctrl+C: quit", theme.baseStyle());
    }
}
