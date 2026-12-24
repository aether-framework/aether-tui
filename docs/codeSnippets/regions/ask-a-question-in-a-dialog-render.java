@Override
public Cmd onEnter(ViewContext context) {
    this.context = context;
    return Cmd.none();
}

@Override
public boolean isOpaque() {
    return false;
}

@Override
public void render(ScreenBuffer screen) {
    Style style = AetherContext.current().theme().baseStyle()
            .withReverse(true);
    String help = "y: yes  Esc: no";
    int width = Math.max(TextWidth.of(question), help.length()) + 2;
    ScreenBuffer box = new ScreenBuffer(width, 2);
    box.fill(0, 0, width, 2, new Cell(" ", style));
    box.putString(1, 0, question, style);
    box.putString(1, 1, help, style);
    Layout.drawCentered(screen, box.toFrame());
}
