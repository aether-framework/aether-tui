@Override
public void render(ScreenBuffer screen) {
    Theme theme = AetherContext.current().theme();
    Style style = theme.baseStyle();
    int width = screen.width();
    int height = screen.height();
    screen.fill(0, 0, width, height, new Cell(" ", style));
    screen.putString(0, 0, "Tasks", style.withBold(true));
    list.render(screen, new Region(0, 1, width, Math.max(0, height - 2)), theme);
    screen.putString(0, height - 1, "Space: done  q: quit", style.withDim(true));
}
