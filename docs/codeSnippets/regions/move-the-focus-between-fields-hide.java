private Cmd toggleNote() {
    if (focus.contains(note)) {
        return focus.remove(note);
    }
    return Cmd.batch(focus.add(note), focus.focus(note));
}

@Override
public void render(ScreenBuffer screen) {
    Theme theme = AetherContext.current().theme();
    screen.fill(0, 0, screen.width(), screen.height(),
            new Cell(" ", theme.baseStyle()));
    row(screen, 0, "Title", title, theme);
    row(screen, 1, "Person", person, theme);
    if (focus.contains(note)) {
        row(screen, 2, "Note", note, theme);
    }
    screen.putString(0, 3, "Tab: next field  F2: note", theme.baseStyle());
}

private static void row(ScreenBuffer screen, int y, String label,
                        TextInput field, Theme theme) {
    String mark = field.isFocused() ? "> " : "  ";
    screen.putString(0, y, mark + label, theme.baseStyle());
    int width = Math.max(0, screen.width() - 9);
    field.render(screen, new Region(9, y, width, 1), theme);
}
