/** Quits on Ctrl+C, whatever the program inside shows. */
record QuitOnControlC(Program inside) implements Program {

    @Override
    public Cmd init() {
        return inside.init();
    }

    @Override
    public Cmd update(Msg msg) {
        if (msg instanceof Msg.Input(
                KeyEvent.CharKey(int key, Modifiers modifiers))
                && key == 'c' && modifiers.control()) {
            return Cmd.quit();
        }
        return inside.update(msg);
    }

    @Override
    public void render(ScreenBuffer screen) {
        inside.render(screen);
    }
}
