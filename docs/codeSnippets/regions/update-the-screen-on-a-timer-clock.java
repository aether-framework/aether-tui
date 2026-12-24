record Second(Instant at) implements Msg { }

private static Cmd nextSecond() {
    return Cmd.every(Duration.ofSeconds(1), Second::new);
}

@Override
public Cmd init() {
    return nextSecond();
}

@Override
public Cmd update(Msg msg) {
    return switch (msg) {
        case Second(Instant at) -> {
            time = LocalTime.ofInstant(at, zone).format(TIME);
            yield nextSecond();
        }
        case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                when key == 'q' || (key == 'c' && modifiers.control()) ->
                Cmd.quit();
        default -> Cmd.none();
    };
}
