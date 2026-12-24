@Override
public void render(ScreenBuffer screen) {
    Theme theme = AetherContext.current().theme();
    screen.fill(0, 0, screen.width(), screen.height(),
            new Cell(" ", theme.baseStyle()));
    int x = 0;
    if (spinner.isRunning()) {
        int width = Math.min(spinner.frames().width(), screen.width());
        int height = Math.min(1, screen.height());
        spinner.render(screen, new Region(0, 0, width, height), theme);
        x = width + 1;
    }
    screen.putString(x, 0, status, theme.baseStyle());
}
