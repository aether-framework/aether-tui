private Cmd submit(String text) {
    if (!text.isBlank()) {
        tasks.add(text.strip());
        list.setItems(tasks.all());
        list.select(tasks.all().size() - 1);
    }
    input.setText("");
    return Cmd.none();
}
