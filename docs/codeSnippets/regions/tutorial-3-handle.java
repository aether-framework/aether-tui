@Override
public DispatchResult handle(Msg msg) {
    return switch (msg) {
        case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                DispatchResult.consumed(Cmd.quit());
        case Msg.Input(KeyEvent key)
                when list.isFocused() && key.equals(Q) ->
                DispatchResult.consumed(Cmd.quit());
        case Msg.Input(KeyEvent key)
                when list.isFocused() && key.equals(SPACE) -> {
            toggle();
            yield DispatchResult.consumed();
        }
        case Msg.Input(KeyEvent key)
                when list.isFocused() && key.equals(D) -> {
            askToDelete();
            yield DispatchResult.consumed();
        }
        case Msg.Input(InputEvent event) -> focus.dispatch(event);
        default -> DispatchResult.ignored();
    };
}
