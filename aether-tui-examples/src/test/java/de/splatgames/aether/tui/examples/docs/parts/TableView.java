package de.splatgames.aether.tui.examples.docs.parts;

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
import de.splatgames.aether.tui.widgets.Table;
import de.splatgames.aether.tui.widgets.Table.Column;
import de.splatgames.aether.tui.widgets.Table.ColumnWidth;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Tasks as a table; s sorts them by minutes. */
public final class TableView implements View {

    /** One row. */
    public record Task(String title, String person, int minutes) {
    }

    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);
    private static final KeyEvent SORT =
            new KeyEvent.CharKey('s', Modifiers.NONE);

    // @start region="show-a-table-columns"
    private final Table<Task> table = new Table<>(List.of(
            new Column<>("Task", ColumnWidth.fill(1), Task::title),
            new Column<>("Person", ColumnWidth.fixed(6), Task::person),
            new Column<>(" Min", ColumnWidth.fixed(4),
                    task -> String.format(Locale.ROOT, "%4d", task.minutes()))));
    private final FocusRing focus = new FocusRing();

    public TableView(List<Task> tasks) {
        table.setRows(tasks);
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        return focus.contains(table) ? Cmd.none() : focus.add(table);
    }

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        int width = screen.width();
        int height = screen.height();
        screen.fill(0, 0, width, height, new Cell(" ", theme.baseStyle()));
        table.render(screen, new Region(0, 0, width, height), theme);
    }
    // @end

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(KeyEvent key) when key.equals(SORT) ->
                    DispatchResult.consumed(sortByMinutes());
            case Msg.Input(var event) -> focus.dispatch(event);
            default -> DispatchResult.ignored();
        };
    }

    Optional<Task> selected() {
        return table.selectedRow();
    }

    // @start region="show-a-table-sort"
    private Cmd sortByMinutes() {
        Task selected = table.selectedRow().orElse(null);
        List<Task> sorted = table.rows().stream()
                .sorted(Comparator.comparingInt(Task::minutes))
                .toList();
        table.setRows(sorted);
        if (selected != null) {
            table.select(sorted.indexOf(selected));
        }
        return Cmd.none();
    }
    // @end
}
