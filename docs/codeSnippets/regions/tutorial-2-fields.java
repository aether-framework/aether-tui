private final TaskList tasks;
private final ListWidget<Task> list = new ListWidget<>(Task::line);
private final TextInput input = new TextInput();
private final FocusRing focus = new FocusRing();

public TaskView(TaskList tasks) {
    this.tasks = tasks;
    list.setItems(tasks.all());
    input.setPlaceholder("New task");
    input.onSubmit(this::submit);
}

@Override
public Cmd onEnter(ViewContext context) {
    return Cmd.batch(focus.add(list), focus.add(input));
}
