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
