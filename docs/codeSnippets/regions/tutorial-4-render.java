@Override
public void render(ScreenBuffer screen) {
    Theme theme = AetherContext.current().theme();
    Style style = theme.baseStyle();
    int width = screen.width();
    int height = screen.height();
    screen.fill(0, 0, width, height, new Cell(" ", style));
    screen.putString(0, 0, "Tasks", style.withBold(true));
    Region middle = new Region(0, 1, width, Math.max(0, height - 3));
    if (spinner.isRunning()) {
        spinner.render(screen, middle, theme);
        screen.putString(2, 1, "Loading", style);
    } else {
        list.render(screen, middle, theme);
    }
    if (height > 2) {
        screen.putString(0, height - 2, "+", style);
        input.render(screen,
                new Region(2, height - 2, Math.max(0, width - 2), 1), theme);
    }
    screen.putString(0, height - 1,
            status.isEmpty() ? hint() : status, style.withDim(true));
}

private String hint() {
    return list.isFocused()
            ? "Space: done  d: delete  Tab: new task  q: quit"
            : "Enter: add  Tab: list  Ctrl+C: quit";
}
