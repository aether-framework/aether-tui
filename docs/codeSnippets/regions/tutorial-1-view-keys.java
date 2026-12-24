public final class TaskView implements View {

    static final KeyEvent CTRL_C = new KeyEvent.CharKey('c', Modifiers.CONTROL);
    private static final KeyEvent Q = new KeyEvent.CharKey('q', Modifiers.NONE);
    private static final KeyEvent SPACE = new KeyEvent.CharKey(' ', Modifiers.NONE);

    private final TaskList tasks;
    private final ListWidget<Task> list = new ListWidget<>(Task::line);

    public TaskView(TaskList tasks) {
        this.tasks = tasks;
        list.setItems(tasks.all());
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(KeyEvent key) when key.equals(Q) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(KeyEvent key) when key.equals(SPACE) -> {
                toggle();
                yield DispatchResult.consumed();
            }
            case Msg.Input(KeyEvent key) -> list.handleKey(key);
            default -> DispatchResult.ignored();
        };
    }

    private void toggle() {
        list.selectedIndex().ifPresent(tasks::toggle);
        list.setItems(tasks.all());
    }
