private void askToDelete() {
    list.selectedItem().ifPresent(task -> {
        String question = "Delete \"" + task.title() + "\"?";
        context.stack().push(new ConfirmDialog(question, () -> {
            tasks.remove(task);
            list.setItems(tasks.all());
        }));
    });
}
