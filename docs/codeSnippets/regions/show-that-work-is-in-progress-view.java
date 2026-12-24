private final Spinner spinner = new Spinner(Spinner.Frames.LINE);

@Override
public Cmd onEnter(ViewContext context) {
    return Cmd.batch(
            spinner.start(),
            Cmd.run(source, Loaded::new, LoadFailed::new));
}

@Override
public DispatchResult handle(Msg msg) {
    return switch (msg) {
        case Loaded(List<String> titles) -> finish(titles.size() + " tasks");
        case LoadFailed(Exception cause) -> finish("Cannot load: " + cause);
        case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                when key == 'q' || (key == 'c' && modifiers.control()) ->
                DispatchResult.consumed(Cmd.quit());
        default -> spinner.handle(msg);
    };
}

private DispatchResult finish(String text) {
    spinner.stop();
    status = text;
    return DispatchResult.consumed();
}
