private void askToDelete() {
    list.selectedItem().ifPresent(task -> context.stack().push(
            new ConfirmView("Delete \"" + task.title() + "\"?",
                    () -> delete(task.id()))));
}

private Cmd delete(int id) {
    tasks.removeIf(task -> task.id() == id);
    list.setItems(tasks);
    return Cmd.none();
}
