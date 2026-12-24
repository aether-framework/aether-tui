public record NewLine(String text) implements Msg {
}

private final ScrollText text = new ScrollText();

public ShowLog(String content) {
    content.lines().forEach(text::add);
}

@Override
public Cmd update(Msg msg) {
    switch (msg) {
        case NewLine(String line) -> text.add(line);
        case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                when key == 'q' || (key == 'c' && modifiers.control()) -> {
            return Cmd.quit();
        }
        case Msg.Input(KeyEvent key) -> text.handleKey(key);
        default -> { }
    }
    return Cmd.none();
}

@Override
public void render(ScreenBuffer screen) {
    Style style = AetherContext.current().theme().baseStyle();
    Region all = new Region(0, 0, screen.width(), screen.height());
    text.render(screen, all, style);
}
