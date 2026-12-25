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
