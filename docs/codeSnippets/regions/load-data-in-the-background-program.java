@Override
public Cmd init() {
    return Cmd.run(source, Loaded::new, LoadFailed::new);
}

@Override
public Cmd update(Msg msg) {
    return switch (msg) {
        case Loaded(List<String> loaded) -> {
            titles = loaded;
            status = loaded.size() + " tasks";
            yield Cmd.none();
        }
        case LoadFailed(Exception cause) -> {
            status = "Cannot load: " + cause;
            yield Cmd.none();
        }
        case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                when key == 'q' || (key == 'c' && modifiers.control()) ->
                Cmd.quit();
        default -> Cmd.none();
    };
}
