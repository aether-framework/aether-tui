private final Checkbox done =
        new Checkbox("Show done tasks", checked -> say("done", checked));
private final Checkbox names =
        new Checkbox("Show names", checked -> say("names", checked));
private final FocusRing focus = new FocusRing();
private String status = "";

private Cmd say(String name, boolean checked) {
    status = name + (checked ? " on" : " off");
    return Cmd.none();
}

@Override
public Cmd onEnter(ViewContext context) {
    return focus.isEmpty()
            ? Cmd.batch(focus.add(done), focus.add(names))
            : Cmd.none();
}

@Override
public void render(ScreenBuffer screen) {
    Theme theme = AetherContext.current().theme();
    int width = screen.width();
    screen.fill(0, 0, width, screen.height(),
            new Cell(" ", theme.baseStyle()));
    done.render(screen, new Region(0, 0, width, 1), theme);
    names.render(screen, new Region(0, 1, width, 1), theme);
    screen.putString(0, 2, status, theme.baseStyle());
}
