@Override
public DispatchResult handle(Msg msg) {
    if (msg instanceof Msg.Input) {
        status = "";
    }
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
        case Loaded(List<Task> read) -> {
            spinner.stop();
            status = "";
            tasks.load(read);
            list.setItems(tasks.all());
            yield DispatchResult.consumed();
        }
        case Failed(String reason) -> {
            spinner.stop();
            notLoaded = "Cannot read the tasks: " + reason;
            status = notLoaded;
            yield DispatchResult.consumed();
        }
        default -> spinner.handle(msg);
    };
}
