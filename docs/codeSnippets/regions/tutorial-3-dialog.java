public final class ConfirmDialog implements View {

    private static final KeyEvent Y = new KeyEvent.CharKey('y', Modifiers.NONE);
    private static final KeyEvent N = new KeyEvent.CharKey('n', Modifiers.NONE);
    private static final KeyEvent ESCAPE =
            new KeyEvent.SpecialKey(SpecialKeyType.ESCAPE, Modifiers.NONE);

    private final String question;
    private final Runnable onYes;
    private ViewContext context;

    public ConfirmDialog(String question, Runnable onYes) {
        this.question = question;
        this.onYes = onYes;
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        this.context = context;
        return Cmd.none();
    }

    @Override
    public boolean isOpaque() {
        return false;
    }

    @Override
    public DispatchResult handle(Msg msg) {
        if (!(msg instanceof Msg.Input(KeyEvent key))) {
            return DispatchResult.ignored();
        }
        if (key.equals(TaskView.CTRL_C)) {
            return DispatchResult.consumed(Cmd.quit());
        }
        if (key.equals(Y)) {
            context.close();
            onYes.run();
        } else if (key.equals(N) || key.equals(ESCAPE)) {
            context.close();
        }
        return DispatchResult.consumed();
    }
