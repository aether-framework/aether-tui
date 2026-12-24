@Override
public Cmd onFocusGained() {
    focused = true;
    return Cmd.none();
}

@Override
public Cmd onFocusLost() {
    focused = false;
    return Cmd.none();
}

public void render(ScreenBuffer screen, Region region, Theme theme) {
    if (region.isEmpty()) {
        return;
    }
    Style style = theme.baseStyle().withReverse(focused);
    ScreenBuffer row = new ScreenBuffer(region.width(), 1);
    row.fill(0, 0, region.width(), 1, new Cell(" ", theme.baseStyle()));
    row.putString(0, 0, (checked ? "[x] " : "[ ] ") + label, style);
    screen.draw(region.x(), region.y(), row.toFrame());
}
