private Cmd submit(String text) {
    if (!tasks.isLoaded()) {
        status = notLoaded;
        return Cmd.none();
    }
    if (text.startsWith("/")) {
        return runCommand(text.substring(1));
    }
    if (!text.isBlank()) {
        tasks.add(text);
        list.setItems(tasks.all());
        list.select(tasks.all().size() - 1);
    }
    input.setText("");
    return Cmd.none();
}

private Cmd runCommand(String line) {
    try {
        Cmd effect = commands.execute(line, context.stack());
        list.setItems(tasks.all());
        input.setText("");
        return effect;
    } catch (CommandException e) {
        status = "Error: " + e.getMessage();
        return Cmd.none();
    }
}
