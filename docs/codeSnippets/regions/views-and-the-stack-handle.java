@Override
public DispatchResult handle(Msg msg) {
    return switch (msg) {
        case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                DispatchResult.consumed(Cmd.quit());
        case Msg.Input(KeyEvent key) when key.equals(DELETE) -> {
            askToDelete();
            yield DispatchResult.consumed();
        }
        case Msg.Input(var event) -> focus.dispatch(event);
        case Loaded(List<String> loaded) -> {
            tasks.clear();
            tasks.addAll(loaded);
            list.setItems(tasks);
            yield DispatchResult.consumed();
        }
        default -> DispatchResult.ignored();
    };
}
