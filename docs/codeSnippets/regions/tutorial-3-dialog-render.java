@Override
public void render(ScreenBuffer screen) {
    Style style = AetherContext.current().theme().baseStyle().withReverse(true);
    String keys = "y: delete  n: keep";
    int wanted = Math.max(TextWidth.of(question), TextWidth.of(keys)) + 4;
    int width = Math.min(screen.width(), wanted);
    ScreenBuffer box = new ScreenBuffer(width, 2);
    box.fill(0, 0, width, 2, new Cell(" ", style));
    box.putString(2, 0, question, style);
    box.putString(2, 1, keys, style);
    Layout.drawCentered(screen, box.toFrame());
}
