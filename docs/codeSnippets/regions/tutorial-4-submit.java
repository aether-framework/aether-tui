private Cmd submit(String text) {
    if (!tasks.isLoaded()) {
        status = notLoaded;
        return Cmd.none();
    }
    if (!text.isBlank()) {
        tasks.add(text);
        list.setItems(tasks.all());
        list.select(tasks.all().size() - 1);
    }
    input.setText("");
    return Cmd.none();
}
