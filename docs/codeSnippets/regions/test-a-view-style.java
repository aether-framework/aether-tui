@Test
void theStatusUsesTheColorsOfTheTheme() {
    TaskView view = new TaskView(List::of);
    Theme theme = Theme.light();
    var context = new AetherContext(
            new TerminalCapabilities(ColorDepth.TRUE_COLOR), theme);
    ScreenBuffer screen = new ScreenBuffer(24, 3);

    context.run(() -> view.render(screen));

    assertEquals(theme.baseStyle(), screen.get(0, 2).style());
}
