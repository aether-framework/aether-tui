private Cmd refresh(List<Task> tasks) {
    int selected = list.selectedItem().map(Task::id).orElse(-1);
    list.setItems(tasks);
    for (int index = 0; index < tasks.size(); index++) {
        if (tasks.get(index).id() == selected) {
            list.select(index);
        }
    }
    return Cmd.none();
}
