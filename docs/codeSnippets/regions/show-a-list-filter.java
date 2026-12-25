private final List<Task> tasks;
private final TextInput filter = new TextInput();

public FilterView(List<Task> tasks) {
    this.tasks = new ArrayList<>(tasks);
    list.setItems(tasks);
    filter.onChange(_ -> showMatches());
    list.onSubmit(task -> markAsDone(task.id()));
}

private Cmd showMatches() {
    String wanted = filter.text().strip().toLowerCase(Locale.ROOT);
    return refresh(tasks.stream()
            .filter(task -> task.title().toLowerCase(Locale.ROOT)
                    .contains(wanted))
            .toList());
}

private Cmd markAsDone(int id) {
    tasks.replaceAll(task -> task.id() == id
            ? new Task(id, task.title(), true) : task);
    return showMatches();
}

@Override
public Cmd onEnter(ViewContext context) {
    return focus.isEmpty()
            ? Cmd.batch(focus.add(filter), focus.add(list)) : Cmd.none();
}
