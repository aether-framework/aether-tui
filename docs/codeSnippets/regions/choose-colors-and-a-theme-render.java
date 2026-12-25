@Override
public void render(ScreenBuffer screen) {
    Theme theme = AetherContext.current().theme();
    Style style = theme.baseStyle();
    Style late = style.withForeground(theme.error()).withBold(true);
    Style done = style.withForeground(theme.success());
    screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", style));
    int next = screen.putString(0, 0, "[late] ", late);
    screen.putString(next, 0, "Buy milk", style);
    next = screen.putString(0, 1, "[done] ", done);
    screen.putString(next, 1, "Call Ada", style.withDim(true));
    screen.putString(0, 2, "q: quit", style);
}
