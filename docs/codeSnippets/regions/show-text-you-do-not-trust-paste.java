@Override
public Cmd update(Msg msg) {
    switch (msg) {
        case Msg.Input(PasteEvent(String text)) -> check(text);
        case Msg.Input(KeyEvent.SpecialKey(SpecialKeyType key, _))
                when key == SpecialKeyType.ENTER && !pasted.isEmpty() -> {
            tasks.addAll(pasted);
            status = pasted.size() + " added";
            pasted = List.of();
        }
        case Msg.Input(KeyEvent.SpecialKey(SpecialKeyType key, _))
                when key == SpecialKeyType.ESCAPE && !pasted.isEmpty() -> {
            status = "Nothing added";
            pasted = List.of();
        }
        case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                when key == 'c' && modifiers.control() -> {
            return Cmd.quit();
        }
        default -> { }
    }
    return Cmd.none();
}

private void check(String text) {
    List<String> lines = text.lines()
            .filter(line -> !line.isBlank())
            .limit(21)   // one more than allowed, to notice too many
            .map(line -> PlainText.clean(line.strip(), 60))
            .toList();
    if (lines.isEmpty()) {
        return;
    }
    boolean tooMany = lines.size() > 20;
    pasted = tooMany ? List.of() : lines;
    status = tooMany ? "At most 20 tasks at once"
            : "Enter: add these " + lines.size() + ", Escape: discard";
}
