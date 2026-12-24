@Override
public MouseMode mouseMode() {
    return MouseMode.ALL_MOTION;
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

@Override
public Cmd onSuspend() {
    return hover.clear();
}
