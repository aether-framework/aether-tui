@Override
public MouseMode mouseMode() {
    return MouseMode.BUTTONS;
}

@Override
public DispatchResult handle(Msg msg) {
    return switch (msg) {
        case Msg.Input(MouseEvent mouse) -> list.handleMouse(mouse);
        case Msg.Input(InputEvent event) -> handleKey(event);
        default -> DispatchResult.ignored();
    };
}
