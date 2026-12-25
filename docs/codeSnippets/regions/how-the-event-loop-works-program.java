final class TracedTasks implements Program {

    record TaskAdded(String title) implements Msg { }

    private final Consumer<String> trace;
    private int tasks;

    TracedTasks(Consumer<String> trace) {
        this.trace = trace;
    }

    @Override
    public Cmd init() {
        trace.accept("init");
        return Cmd.none();
    }

    @Override
    public Cmd update(Msg msg) {
        return switch (msg) {
            case Msg.Input(ResizeEvent(int columns, int rows)) -> {
                trace.accept("update: window of " + columns + " x " + rows);
                yield Cmd.none();
            }
            case TaskAdded(String title) -> {
                tasks++;
                trace.accept("update: added " + title);
                yield Cmd.none();
            }
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                    when key == 'q' || (key == 'c' && modifiers.control()) -> {
                trace.accept("update: quit");
                yield Cmd.quit();
            }
            default -> Cmd.none();
        };
    }

    @Override
    public void render(ScreenBuffer screen) {
        screen.putString(0, 0, "Tasks: " + tasks, Style.DEFAULT);
        trace.accept("render: " + tasks + " tasks");
    }
}
