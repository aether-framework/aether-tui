private final ListWidget<Task> list = new ListWidget<>(
        task -> (task.done() ? "[x] " : "[ ] ") + task.title());
private final FocusRing focus = new FocusRing();
private String status = "Enter: pick";

public PickView(List<Task> tasks) {
    list.setItems(tasks);
    list.onSubmit(task -> {
        status = "Picked: " + task.title();
        return Cmd.none();
    });
}

@Override
public Cmd onEnter(ViewContext context) {
    return focus.contains(list) ? Cmd.none() : focus.add(list);
}

@Override
public DispatchResult handle(Msg msg) {
    return switch (msg) {
        case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                DispatchResult.consumed(Cmd.quit());
        case Msg.Input(MouseEvent mouse) -> list.handleMouse(mouse);
        case Msg.Input(var event) -> focus.dispatch(event);
        case Loaded(var tasks) -> DispatchResult.consumed(refresh(tasks));
        default -> DispatchResult.ignored();
    };
}
