private Cmd submit(String text) {
    if (text.isBlank()) {
        return Cmd.none();
    }
    if (!text.startsWith("/")) {
        input.setText("");
        tasks.add(text);
        show("added: " + text);
        return Cmd.none();
    }
    try {
        Cmd effect = registry.execute(text.substring(1), context.stack());
        input.setText("");
        return effect;
    } catch (CommandException e) {
        show("error: " + e.getMessage());
        return Cmd.none();
    }
}
