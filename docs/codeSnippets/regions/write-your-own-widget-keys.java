public final class Checkbox implements Focusable {

    private static final KeyEvent SPACE =
            new KeyEvent.CharKey(' ', Modifiers.NONE);

    private final String label;
    private final Function<Boolean, Cmd> onChange;
    private boolean checked;
    private boolean focused;

    public Checkbox(String label, Function<Boolean, Cmd> onChange) {
        this.label = label;
        this.onChange = onChange;
    }

    @Override
    public DispatchResult handleKey(KeyEvent key) {
        if (!key.equals(SPACE)) {
            return DispatchResult.ignored();
        }
        checked = !checked;
        return DispatchResult.consumed(onChange.apply(checked));
    }
