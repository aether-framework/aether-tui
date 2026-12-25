public final class ReloadView
        implements TeaView<ReloadView.Model, ReloadView.Event> {

    public record Model(List<String> tasks, boolean loading, String error) {
    }

    public sealed interface Event extends Msg {
        record Reload() implements Event { }
        record Loaded(List<String> tasks) implements Event { }
        record Failed(String reason) implements Event { }
        record Close() implements Event { }
    }

    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);

    private final Callable<List<String>> source;
    private final Keymap<Event> keys = new Keymap<>();

    public ReloadView(Callable<List<String>> source) {
        this.source = source;
        keys.bind(new KeyEvent.CharKey('r', Modifiers.NONE), "reload",
                new Event.Reload());
        keys.bind(new KeyEvent.CharKey('q', Modifiers.NONE), "close",
                new Event.Close());
    }
