public final class SettingsView implements View {

    private final Keymap<Supplier<Cmd>> keys = new Keymap<>();
    private boolean showDone = true;
    private ViewContext context;

    public SettingsView() {
        keys.bind(new KeyEvent.CharKey(' ', Modifiers.NONE), "change",
                this::toggle);
        keys.bind(new SpecialKey(SpecialKeyType.ESCAPE, Modifiers.NONE),
                "back", this::close);
        keys.bind(new KeyEvent.CharKey('c', Modifiers.CONTROL), "quit",
                Cmd::quit);
    }

    public boolean showDone() {
        return showDone;
    }

    private Cmd toggle() {
        showDone = !showDone;
        return Cmd.none();
    }

    private Cmd close() {
        context.close();
        return Cmd.none();
    }
