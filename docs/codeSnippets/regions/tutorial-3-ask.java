private void askToDelete() {
    list.selectedIndex().ifPresent(index -> {
        String question = "Delete \"" + tasks.all().get(index).title() + "\"?";
        context.stack().push(new ConfirmDialog(question, () -> {
            tasks.remove(index);
            list.setItems(tasks.all());
        }));
    });
}
