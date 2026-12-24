public final class FormView implements View {

    private static final KeyEvent F2 = new KeyEvent.FunctionKey(2, Modifiers.NONE);
    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);

    private final TextInput title = new TextInput();
    private final TextInput person = new TextInput();
    private final TextInput note = new TextInput();
    private final FocusRing focus = new FocusRing();

    @Override
    public Cmd onEnter(ViewContext context) {
        if (!focus.isEmpty()) {
            return Cmd.none();
        }
        return Cmd.batch(focus.add(title), focus.add(person));
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(KeyEvent key) when key.equals(F2) ->
                    DispatchResult.consumed(toggleNote());
            case Msg.Input(var event) -> focus.dispatch(event);
            default -> DispatchResult.ignored();
        };
    }
