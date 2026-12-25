static boolean isQuit(KeyEvent event) {
    if (!(event instanceof KeyEvent.CharKey(int key, Modifiers modifiers))) {
        return false;
    }
    return (key == 'q' && modifiers.isNone())
            || (key == 'c' && modifiers.equals(Modifiers.CONTROL));
}
