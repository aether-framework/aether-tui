private static final KeyEvent TAB =
        new KeyEvent.SpecialKey(SpecialKeyType.TAB, Modifiers.NONE);

@Override
public DispatchResult handle(Msg msg) {
    return switch (msg) {
        case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                DispatchResult.consumed(Cmd.quit());
        case Msg.Input(KeyEvent key)
                when key.equals(TAB) && input.text().startsWith("/") -> {
            completion.complete();
            yield DispatchResult.consumed();
        }
        case Msg.Input(InputEvent event) -> {
            completion.clear();
            yield focus.dispatch(event);
        }
        default -> DispatchResult.ignored();
    };
}
