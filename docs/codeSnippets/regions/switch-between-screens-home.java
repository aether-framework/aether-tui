private final SettingsView settings = new SettingsView();
private final Keymap<Supplier<Cmd>> keys = new Keymap<>();
private List<String> shown = List.of();
private ViewContext context;

public HomeView() {
    keys.bind(new KeyEvent.FunctionKey(2, Modifiers.NONE), "settings",
            this::openSettings);
    keys.bind(new KeyEvent.CharKey('c', Modifiers.CONTROL), "quit",
            Cmd::quit);
}

private Cmd openSettings() {
    context.stack().push(settings);
    return Cmd.none();
}

@Override
public Cmd onEnter(ViewContext context) {
    this.context = context;
    return onResume();
}

@Override
public Cmd onResume() {
    shown = settings.showDone()
            ? List.of("[ ] Buy milk", "[x] Call Ada")
            : List.of("[ ] Buy milk");
    return Cmd.none();
}
