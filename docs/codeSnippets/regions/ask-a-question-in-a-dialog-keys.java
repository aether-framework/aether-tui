private final Keymap<Supplier<Cmd>> keys = new Keymap<>();
private final String question;
private ViewContext context;

public ConfirmView(String question, Supplier<Cmd> onYes) {
    this.question = question;
    Modifiers none = Modifiers.NONE;
    keys.bind(new CharKey('y', none), "yes", () -> close(onYes));
    keys.bind(new CharKey('n', none), "no", () -> close(Cmd::none));
    keys.bind(new SpecialKey(SpecialKeyType.ESCAPE, none), "no",
            () -> close(Cmd::none));
    keys.bind(new CharKey('c', Modifiers.CONTROL), "quit", Cmd::quit);
}

private Cmd close(Supplier<Cmd> answer) {
    context.close();
    return answer.get();
}

@Override
public DispatchResult handle(Msg msg) {
    return msg instanceof Msg.Input(KeyEvent key)
            ? Keymap.dispatch(keys, key)
            : DispatchResult.ignored();
}
