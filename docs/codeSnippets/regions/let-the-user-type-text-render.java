@Override
public void render(ScreenBuffer screen) {
    Theme theme = AetherContext.current().theme();
    Style style = theme.baseStyle();
    int width = screen.width();
    screen.fill(0, 0, width, screen.height(), new Cell(" ", style));
    int start = screen.putString(0, 0, "New task: ", style);
    title.render(screen,
            new Region(start, 0, Math.max(0, width - start), 1), theme);
    screen.putString(start, 1, problem, style.withForeground(theme.error()));
    for (int row = 0; row < tasks.size(); row++) {
        screen.putString(0, row + 2, "- " + tasks.get(row), style);
    }
}
