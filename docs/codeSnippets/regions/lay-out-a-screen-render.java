@Override
public void render(ScreenBuffer screen) {
    Theme theme = AetherContext.current().theme();
    int width = screen.width();
    int height = screen.height();
    screen.fill(0, 0, width, height, new Cell(" ", theme.baseStyle()));
    if (width < 20 || height < 4) {
        screen.putString(0, 0, "Window too small", theme.baseStyle());
        return;
    }
    screen.putString(0, 0, "Tasks", theme.baseStyle().withBold(true));
    screen.putString(0, height - 1, "Ctrl+C: quit", theme.baseStyle());

    Region body = new Region(0, 1, width, height - 2);
    int left = width >= TWO_PANES ? width / 3 : 0;
    people.render(screen,
            new Region(body.x(), body.y(), left, body.height()), theme);
    int start = left == 0 ? 0 : left + 1;
    tasks.render(screen, new Region(start, body.y(),
            width - start, body.height()), theme);
}
