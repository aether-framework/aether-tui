@Override
public Cmd update(Msg msg) {
    return switch (msg) {
        case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                when key == 'q' || (key == 'c' && modifiers.control()) ->
                Cmd.quit();
        default -> spinner.handle(msg)
                instanceof DispatchResult.Consumed(Cmd next)
                ? next : Cmd.none();
    };
}
