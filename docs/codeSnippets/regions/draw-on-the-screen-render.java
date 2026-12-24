@Override
public void render(ScreenBuffer screen) {
    Theme theme = AetherContext.current().theme();
    Style style = theme.baseStyle();
    int width = screen.width();
    int height = screen.height();
    screen.fill(0, 0, width, height, new Cell(" ", style));

    int next = screen.putString(0, 0, "Tasks ", style.withBold(true));
    screen.putString(next, 0, tasks.size() + " open",
            style.withForeground(theme.accent()));

    Box.draw(screen, 0, 1, 20, tasks.size() + 2, style);
    ScreenBuffer inside = new ScreenBuffer(18, tasks.size());
    inside.fill(0, 0, 18, tasks.size(), new Cell(" ", style));
    for (int row = 0; row < tasks.size(); row++) {
        inside.putString(0, row, tasks.get(row), style);
    }
    screen.draw(1, 2, inside.toFrame());

    screen.putString(0, height - 1, "q: quit", style.withDim(true));
}
