@Override
public MouseMode mouseMode() {
    return MouseMode.ALL_MOTION;
}

@Override
public DispatchResult handle(Msg msg) {
    return switch (msg) {
        case Msg.Input(MouseEvent mouse) -> handleMouse(mouse);
        case Msg.Input(InputEvent event) -> handleKey(event);
        default -> DispatchResult.ignored();
    };
}

private DispatchResult handleMouse(MouseEvent mouse) {
    if (hover.handle(mouse) instanceof DispatchResult.Consumed onButton) {
        return onButton;
    }
    DispatchResult onList = list.handleMouse(mouse);
    if (onList instanceof DispatchResult.Consumed(Cmd effect)
            && mouse.action() == MouseEvent.Action.PRESS) {
        return DispatchResult.consumed(
                Cmd.batch(effect, focus.focus(list)));
    }
    return onList;
}
