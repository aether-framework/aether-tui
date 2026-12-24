private final TaskList tasks;
private final Callable<List<Task>> loader;
private final ListWidget<Task> list = new ListWidget<>(Task::line);
private final TextInput input = new TextInput();
private final FocusRing focus = new FocusRing();
private final Spinner spinner = new Spinner();
private String notLoaded = "Still loading. Press Enter again later.";
private String status = "";
private ViewContext context;

public TaskView(TaskList tasks, Callable<List<Task>> loader) {
    this.tasks = tasks;
    this.loader = loader;
    input.setPlaceholder("New task");
    input.onSubmit(this::submit);
}
