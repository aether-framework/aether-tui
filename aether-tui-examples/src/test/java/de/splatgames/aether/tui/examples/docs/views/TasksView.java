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

    /** Another part of the program has loaded the tasks again. */
    public record Loaded(List<String> tasks) implements Msg {
    }

    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);
    private static final KeyEvent DELETE =
            new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.DELETE, Modifiers.NONE);

    private final List<String> tasks =
            new ArrayList<>(List.of("Buy milk", "Call Ada", "Water the plants"));
    private final ListWidget<String> list = new ListWidget<>(task -> task);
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
            case Loaded(List<String> loaded) -> {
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
                new ConfirmView("Delete \"" + task + "\"?", () -> delete(task))));
    }

    private void delete(String task) {
        tasks.remove(task);
        list.setItems(tasks);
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
