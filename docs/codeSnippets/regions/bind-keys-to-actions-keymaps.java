private final Keymap<Supplier<Cmd>> everywhere = new Keymap<>();
private final Keymap<Supplier<Cmd>> letters = new Keymap<>();

public ShortcutsView() {
    everywhere
            .bind(ctrl('n'), "Ctrl+N: new task", () -> focus.focus(field))
            .bind(ctrl('c'), "Ctrl+C: quit", Cmd::quit);
    letters
            .bind(letter('d'), "d: delete", this::delete)
            .bind(letter('q'), "q: quit", Cmd::quit);
    list.setItems(tasks);
    field.setPlaceholder("New task");
    field.onSubmit(this::add);
}

private static KeyEvent ctrl(char letter) {
    return new KeyEvent.CharKey(letter, Modifiers.CONTROL);
}

private static KeyEvent letter(char letter) {
    return new KeyEvent.CharKey(letter, Modifiers.NONE);
}
