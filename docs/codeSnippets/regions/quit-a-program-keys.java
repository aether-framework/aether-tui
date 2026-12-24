@Override
public Cmd update(Msg msg) {
    if (!(msg instanceof Msg.Input(
            KeyEvent.CharKey(int key, Modifiers modifiers)))) {
        return Cmd.none();
    }
    boolean controlC = key == 'c' && modifiers.control();
    if (asking) {
        return answer(key, controlC);
    }
    if (key == 'q' || controlC) {
        asking = changed;
        return changed ? Cmd.none() : Cmd.quit();
    }
    if (key == 'a') {
        titles.add("New task");
        changed = true;
    }
    return Cmd.none();
}

private Cmd answer(int key, boolean controlC) {
    if (key == 'y' || key == 'n' || controlC) {
        save = key == 'y';
        return Cmd.quit();
    }
    asking = false;
    return Cmd.none();
}
