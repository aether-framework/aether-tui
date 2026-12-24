@Override
public DispatchResult handle(Msg msg) {
    if (msg instanceof Msg.Input(KeyEvent key)) {
        DispatchResult result = Keymap.dispatch(everywhere, key);
        if (!result.isConsumed()) {
            result = focus.dispatch(key);
        }
        if (!result.isConsumed()) {
            result = Keymap.dispatch(letters, key);
        }
        return result;
    }
    return msg instanceof Msg.Input(var event)
            ? focus.dispatch(event)
            : DispatchResult.ignored();
}
