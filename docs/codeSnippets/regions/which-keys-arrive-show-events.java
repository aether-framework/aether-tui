public final class ShowEvents implements Program {

    private static final int KEPT = 100;

    private final List<String> lines = new ArrayList<>();

    @Override
    public Cmd init() {
        return Cmd.mouseMode(MouseMode.BUTTONS);
    }

    @Override
    public Cmd update(Msg msg) {
        if (msg instanceof Msg.Input(InputEvent event)) {
            if (event instanceof KeyEvent.CharKey(int key, Modifiers modifiers)
                    && key == 'c' && modifiers.control()) {
                return Cmd.quit();
            }
            lines.addFirst(describe(event));
            if (lines.size() > KEPT) {
                lines.removeLast();
            }
        }
        return Cmd.none();
    }

    private static String describe(InputEvent event) {
        return switch (event) {
            case KeyEvent.CharKey(int key, Modifiers modifiers) ->
                    String.format(Locale.ROOT, "CharKey %s U+%04X ",
                            Character.toString(key), key) + names(modifiers);
            case KeyEvent.SpecialKey(SpecialKeyType key, Modifiers modifiers) ->
                    "SpecialKey " + key + " " + names(modifiers);
            case KeyEvent.FunctionKey(int number, Modifiers modifiers) ->
                    "FunctionKey " + number + " " + names(modifiers);
            case MouseEvent mouse ->
                    "MouseEvent " + mouse.action() + " " + mouse.button()
                            + " x=" + mouse.x() + " y=" + mouse.y() + " "
                            + names(mouse.modifiers());
            case PasteEvent(String text) ->
                    "PasteEvent " + text.length() + " chars";
            case ResizeEvent resize ->
                    "ResizeEvent " + resize.columns() + " x " + resize.rows();
        };
    }

    private static String names(Modifiers modifiers) {
        return (modifiers.control() ? "CONTROL " : "")
                + (modifiers.alt() ? "ALT " : "")
                + (modifiers.shift() ? "SHIFT " : "")
                + (modifiers.meta() ? "META" : "");
    }

    @Override
    public void render(ScreenBuffer screen) {
        Style style = AetherContext.current().theme().baseStyle();
        Cell blank = new Cell(" ", style);
        screen.fill(0, 0, screen.width(), screen.height(), blank);
        screen.putString(0, 0, "Press any key. Ctrl+C: quit", style);
        for (int row = 0; row < lines.size(); row++) {
            screen.putString(0, row + 1, lines.get(row), style);
        }
    }

    public static void main(String[] args) throws IOException {
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(new ShowEvents());
        }
    }
}
