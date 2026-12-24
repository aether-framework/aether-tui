package de.splatgames.aether.tui.examples.docs.parts;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.docs.parts.PickView.Task;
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
import de.splatgames.aether.tui.widgets.TextInput;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A text field that filters the list below it; Enter in the list marks a task as done. */
public final class FilterView implements View {

    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);

    private final ListWidget<Task> list = new ListWidget<>(
            task -> (task.done() ? "[x] " : "[ ] ") + task.title());
    private final FocusRing focus = new FocusRing();

    // @start region="show-a-list-filter"
    private final List<Task> tasks;
    private final TextInput filter = new TextInput();

    public FilterView(List<Task> tasks) {
        this.tasks = new ArrayList<>(tasks);
        list.setItems(tasks);
        filter.onChange(_ -> showMatches());
        list.onSubmit(task -> markAsDone(task.id()));
    }

    private Cmd showMatches() {
        String wanted = filter.text().strip().toLowerCase(Locale.ROOT);
        return refresh(tasks.stream()
                .filter(task -> task.title().toLowerCase(Locale.ROOT)
                        .contains(wanted))
                .toList());
    }

    private Cmd markAsDone(int id) {
        tasks.replaceAll(task -> task.id() == id
                ? new Task(id, task.title(), true) : task);
        return showMatches();
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        return focus.isEmpty()
                ? Cmd.batch(focus.add(filter), focus.add(list)) : Cmd.none();
    }
    // @end

    private Cmd refresh(List<Task> shown) {
        int selected = list.selectedItem().map(Task::id).orElse(-1);
        list.setItems(shown);
        for (int index = 0; index < shown.size(); index++) {
            if (shown.get(index).id() == selected) {
                list.select(index);
            }
        }
        return Cmd.none();
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(var event) -> focus.dispatch(event);
            default -> DispatchResult.ignored();
        };
    }

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        int width = screen.width();
        screen.fill(0, 0, width, screen.height(), new Cell(" ", theme.baseStyle()));
        int start = screen.putString(0, 0, "Filter: ", theme.baseStyle());
        filter.render(screen, new Region(start, 0, Math.max(0, width - start), 1), theme);
        list.render(screen, new Region(0, 1, width, Math.max(0, screen.height() - 1)), theme);
        if (list.items().isEmpty()) {
            screen.putString(0, 1, "No task matches", theme.baseStyle());
        }
    }
}
