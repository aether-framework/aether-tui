@Override
public Cmd onEnter(ViewContext context) {
    Cmd added = focus.contains(tasks) ? Cmd.none() : focus.add(tasks);
    return Cmd.batch(added, resized(context.columns()));
}

private Cmd resized(int columns) {
    if (columns < TWO_PANES) {
        return focus.remove(people);
    }
    return focus.contains(people) ? Cmd.none() : focus.add(people);
}

@Override
public DispatchResult handle(Msg msg) {
    return switch (msg) {
        case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                DispatchResult.consumed(Cmd.quit());
        case Msg.Input(ResizeEvent(int columns, _)) ->
                DispatchResult.consumed(resized(columns));
        case Msg.Input(var event) -> focus.dispatch(event);
        default -> DispatchResult.ignored();
    };
}
