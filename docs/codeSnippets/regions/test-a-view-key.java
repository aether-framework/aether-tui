private final ViewStack stack = new ViewStack();

@Test
void spaceMarksTheSelectedTaskAsDone() {
    stack.push(new TaskView(List::of));
    Cmd _ = stack.init();
    send(new Msg.Input(new ResizeEvent(24, 3)));
    send(new TaskView.Loaded(List.of("Buy milk", "Call Ada")));

    send(key(SpecialKeyType.DOWN));
    send(key(' ', Modifiers.NONE));

    assertEquals("""
            [ ] Buy milk
            [x] Call Ada
            Space: done
            """, Screens.draw(24, 3, stack::render));
}

private void send(Msg msg) {
    Cmd _ = stack.update(msg);
}

private static Msg key(char letter, Modifiers modifiers) {
    return new Msg.Input(new KeyEvent.CharKey(letter, modifiers));
}

private static Msg key(SpecialKeyType type) {
    return new Msg.Input(new KeyEvent.SpecialKey(type, Modifiers.NONE));
}
