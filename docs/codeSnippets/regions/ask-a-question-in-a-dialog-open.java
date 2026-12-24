private void askToDelete() {
    list.selectedItem().ifPresent(task -> context.stack().push(
            new ConfirmView("Delete \"" + task + "\"?", () -> delete(task))));
}

private void delete(String task) {
    tasks.remove(task);
    list.setItems(tasks);
}
