package de.splatgames.aether.tui.examples;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.TextWidth;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.Align;
import de.splatgames.aether.tui.view.KeyBinding;
import de.splatgames.aether.tui.view.Keymap;
import de.splatgames.aether.tui.view.Layout;
import de.splatgames.aether.tui.view.TeaView;
import de.splatgames.aether.tui.view.TeaViewHost;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.view.ViewStack;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NonBlocking;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * A counter written in the Elm Architecture, with a loading task, a spinner animation and a
 * confirmation dialog.
 *
 * <p>The demo shows each part of {@link TeaView} and {@link TeaViewHost} once:</p>
 * <ul>
 *   <li>the <b>counter</b> keeps its whole state in an immutable record and changes it only in
 *       its pure {@code update}; its {@link Keymap} binds messages, not runnables: {@code +} and
 *       {@code -} change the count, {@code l} starts loading, {@code q} and Ctrl+C ask to
 *       quit;</li>
 *   <li><b>loading</b> returns a {@link Cmd#run} whose work sleeps for 800 milliseconds on a
 *       background thread, together with a {@link Cmd#every} tick that turns the spinner; the
 *       update re-issues the tick only while loading, so the animation stops by itself when the
 *       result arrives;</li>
 *   <li>asking to quit pushes a <b>confirmation dialog</b> - itself a {@code TeaView} - from the
 *       counter's route; the dialog is modal but not opaque, so the counter stays visible and keeps
 *       animating behind it; {@code y} closes it with {@link Cmd#quit()}, any other key just closes
 *       it.</li>
 * </ul>
 *
 * <h2>Running</h2>
 * <p>Build with {@code mvn -B clean verify}, then run from the repository root in a real
 * terminal:</p>
 * <pre>{@code
 * CP=aether-tui-terminal/target/classes:aether-tui-engine/target/classes
 * CP=$CP:aether-tui-api/target/classes:aether-tui-examples/target/classes
 * java --enable-native-access=ALL-UNNAMED -cp "$CP" de.splatgames.aether.tui.examples.TeaViewDemo
 * }</pre>
 *
 * @author Erik Pförtner
 * @see TeaView
 * @see TeaViewHost
 * @see ViewStack
 * @since 0.1.0
 */
public final class TeaViewDemo {

    /**
     * The interval of the spinner animation.
     */
    @NotNull
    private static final Duration SPIN_INTERVAL = Duration.ofMillis(80);

    /**
     * How long the simulated loading work takes.
     */
    @NotNull
    private static final Duration LOAD_TIME = Duration.ofMillis(800);

    /**
     * The frames of the spinner, one per tick.
     */
    @NotNull
    private static final String SPINNER = "|/-\\";

    /**
     * Prevents instantiation; the demo is only reachable through {@link #main(String[])}.
     */
    private TeaViewDemo() {
    }

    /**
     * Runs the demo until the quit dialog is confirmed or input ends.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TeaViewDemo.main(new String[0]);
     * }</pre>
     *
     * @param args ignored
     * @throws IOException if standard input or output is not a terminal, or terminal I/O fails
     */
    @Blocking
    public static void main(@NotNull final String[] args) throws IOException {
        final ViewStack stack = new ViewStack();
        stack.push(new TeaViewHost<>(new Counter()));
        try (Terminal terminal = Terminal.open();
             EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(stack);
        }
    }

    /**
     * Returns a short human-readable name of a key, for the help line.
     *
     * @param key the key; must not be {@code null}
     * @return the name, for example {@code "Ctrl+C"} or {@code "+"}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static String keyName(@NotNull final KeyEvent key) {
        if (key instanceof KeyEvent.CharKey(int codePoint, Modifiers modifiers)) {
            final String name = Character.toString(modifiers.control() ? Character.toUpperCase(codePoint) : codePoint);
            return modifiers.control() ? "Ctrl+" + name : name;
        }
        return key.toString();
    }

    /**
     * The state of the counter.
     *
     * @param count   the current count
     * @param spinner the number of spinner ticks received while loading
     * @param loading whether the loading work is running
     * @param status  the status line; never {@code null}
     */
    private record CounterModel(int count, int spinner, boolean loading, @NotNull String status) {

        /**
         * Validates the status.
         *
         * @param count   the current count
         * @param spinner the number of spinner ticks received while loading
         * @param loading whether the loading work is running
         * @param status  the status line; must not be {@code null}
         * @throws NullPointerException if {@code status} is {@code null}
         */
        private CounterModel {
            Objects.requireNonNull(status, "status");
        }

        /**
         * Returns a copy with another count.
         *
         * @param newCount the count of the copy
         * @return the copy; never {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        private CounterModel withCount(final int newCount) {
            return new CounterModel(newCount, this.spinner, this.loading, this.status);
        }

        /**
         * Returns a copy with the spinner advanced by one frame.
         *
         * @return the copy; never {@code null}
         */
        @Contract(value = "-> new", pure = true)
        @NotNull
        private CounterModel withNextSpinnerFrame() {
            return new CounterModel(this.count, this.spinner + 1, this.loading, this.status);
        }

        /**
         * Returns a copy with another loading flag and status line.
         *
         * @param newLoading whether the loading work is running in the copy
         * @param newStatus  the status line of the copy; must not be {@code null}
         * @return the copy; never {@code null}
         */
        @Contract(value = "_, _ -> new", pure = true)
        @NotNull
        private CounterModel withLoading(final boolean newLoading, @NotNull final String newStatus) {
            return new CounterModel(this.count, this.spinner, newLoading, newStatus);
        }
    }

    /**
     * The messages of the counter.
     *
     * <p>Sealed, so the counter's {@code update} handles every case without a default branch.</p>
     */
    private sealed interface CounterMsg extends Msg {

        /**
         * Adds one to the count.
         */
        record Increment() implements CounterMsg {
        }

        /**
         * Subtracts one from the count.
         */
        record Decrement() implements CounterMsg {
        }

        /**
         * Starts the loading work, unless it is already running.
         */
        record Load() implements CounterMsg {
        }

        /**
         * A tick of the spinner animation.
         *
         * @param at when the tick fired; never {@code null}
         */
        record Spin(@NotNull Instant at) implements CounterMsg {
        }

        /**
         * The result of the loading work.
         *
         * @param text what the work returned; never {@code null}
         */
        record Loaded(@NotNull String text) implements CounterMsg {
        }

        /**
         * The failure of the loading work.
         *
         * @param cause what the work threw; never {@code null}
         */
        record LoadFailed(@NotNull Exception cause) implements CounterMsg {
        }

        /**
         * A request to quit, which opens the confirmation dialog.
         */
        record AskQuit() implements CounterMsg {
        }
    }

    /**
     * The counter view: the bottom and only permanent view of the demo.
     *
     * <p>Its model lives in its {@link TeaViewHost}; the view itself holds only the keymap and the
     * context of the current stay. Used only on the event loop thread.</p>
     */
    private static final class Counter implements TeaView<CounterModel, CounterMsg> {

        /**
         * The shortcuts, bound to messages of the counter.
         */
        @NotNull
        private final Keymap<CounterMsg> keymap = new Keymap<CounterMsg>()
                .bind(new KeyEvent.CharKey('+', Modifiers.NONE), "increment", new CounterMsg.Increment())
                .bind(new KeyEvent.CharKey('-', Modifiers.NONE), "decrement", new CounterMsg.Decrement())
                .bind(new KeyEvent.CharKey('l', Modifiers.NONE), "load", new CounterMsg.Load())
                .bind(new KeyEvent.CharKey('q', Modifiers.NONE), "quit", new CounterMsg.AskQuit())
                .bind(new KeyEvent.CharKey('c', Modifiers.CONTROL), "quit", new CounterMsg.AskQuit());

        /**
         * The context of the current stay; {@code null} until the first {@code init}.
         */
        @Nullable
        private ViewContext context;

        /**
         * Creates the counter.
         */
        private Counter() {
        }

        /**
         * Remembers the context and starts at zero.
         *
         * @param context the handle of this stay; never {@code null}
         * @return the initial model without a command; never {@code null}
         */
        @Override
        @NonBlocking
        @NotNull
        public Next<CounterModel> init(@NotNull final ViewContext context) {
            this.context = context;
            return Next.of(new CounterModel(0, 0, false, "press l to load"));
        }

        /**
         * Passes the counter's own messages to {@code update}, looks keys up in the keymap, and
         * ignores everything else.
         *
         * @param model the current model; never {@code null}
         * @param msg   the message; never {@code null}
         * @return the route of the message; never {@code null}
         */
        @Override
        @NonBlocking
        @NotNull
        public Route<CounterMsg> route(@NotNull final CounterModel model, @NotNull final Msg msg) {
            return switch (msg) {
                case CounterMsg own -> Route.update(own);
                case Msg.Input(KeyEvent key) -> this.keymap.actionFor(key).map(this::perform).orElseGet(Route::ignore);
                default -> Route.ignore();
            };
        }

        /**
         * Turns a key binding's message into a route.
         *
         * <p>Opening the dialog changes the stack, which {@code update} must not do, so
         * {@link CounterMsg.AskQuit} is performed here and consumed without a model change.</p>
         *
         * @param action the message bound to the pressed key; must not be {@code null}
         * @return a handled route for {@link CounterMsg.AskQuit}, an update route otherwise; never
         *         {@code null}
         * @throws NullPointerException if the counter has not been initialized
         */
        @NotNull
        private Route<CounterMsg> perform(@NotNull final CounterMsg action) {
            if (action instanceof CounterMsg.AskQuit) {
                Objects.requireNonNull(this.context, "context").stack().push(new TeaViewHost<>(new ConfirmQuit()));
                return Route.handled(Cmd.none());
            }
            return Route.update(action);
        }

        /**
         * Computes the next model.
         *
         * @param model the current model; never {@code null}
         * @param msg   the message; never {@code null}
         * @return the next model and, for loading and spinning, the next command; never
         *         {@code null}
         */
        @Override
        @NonBlocking
        @Contract(pure = true)
        @NotNull
        public Next<CounterModel> update(@NotNull final CounterModel model, @NotNull final CounterMsg msg) {
            return switch (msg) {
                case CounterMsg.Increment increment -> Next.of(model.withCount(model.count() + 1));
                case CounterMsg.Decrement decrement -> Next.of(model.withCount(model.count() - 1));
                case CounterMsg.Load load -> model.loading()
                        ? Next.of(model)
                        : Next.of(model.withLoading(true, "loading"), Cmd.batch(
                                Cmd.run(() -> {
                                    Thread.sleep(LOAD_TIME);
                                    return "loaded after " + LOAD_TIME.toMillis() + " ms";
                                }, CounterMsg.Loaded::new, CounterMsg.LoadFailed::new),
                                Cmd.every(SPIN_INTERVAL, CounterMsg.Spin::new)));
                case CounterMsg.Spin spin -> model.loading()
                        ? Next.of(model.withNextSpinnerFrame(), Cmd.every(SPIN_INTERVAL, CounterMsg.Spin::new))
                        : Next.of(model);
                case CounterMsg.Loaded(String text) -> Next.of(model.withLoading(false, text));
                case CounterMsg.LoadFailed(Exception cause) -> Next.of(model.withLoading(false, "failed: " + cause));
                case CounterMsg.AskQuit askQuit -> Next.of(model);
            };
        }

        /**
         * Draws the whole screen: title, count, status with spinner, and the help line.
         *
         * @param model  the current model; never {@code null}
         * @param screen the buffer to draw into; never {@code null}
         */
        @Override
        @NonBlocking
        public void render(@NotNull final CounterModel model, @NotNull final ScreenBuffer screen) {
            final Theme theme = AetherContext.current().theme();
            final Style base = theme.baseStyle();
            screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", base));
            final String title = "Aether TUI TEA demo";
            screen.putString(Layout.offset(screen.width(), TextWidth.of(title), Align.CENTER), 1, title,
                    base.withForeground(theme.accent()).withBold(true));
            screen.putString(2, 3, "count: " + model.count(), base.withBold(true));
            final String spinner = model.loading() ? SPINNER.charAt(model.spinner() % SPINNER.length()) + " " : "  ";
            screen.putString(2, 5, spinner + model.status(),
                    model.loading() ? base.withForeground(theme.accent()) : base.withForeground(theme.success()));
            final StringBuilder help = new StringBuilder();
            for (final KeyBinding<CounterMsg> binding : this.keymap.bindings()) {
                help.append(keyName(binding.trigger())).append(' ').append(binding.description()).append("   ");
            }
            screen.putString(2, 7, help.toString().strip(), base.withDim(true));
        }
    }

    /**
     * The messages of the confirmation dialog.
     */
    private sealed interface ConfirmMsg extends Msg {

        /**
         * The user confirmed.
         */
        record Yes() implements ConfirmMsg {
        }

        /**
         * The user declined.
         */
        record No() implements ConfirmMsg {
        }
    }

    /**
     * A modal confirmation dialog drawn over the counter, whose model is whether the user
     * confirmed.
     *
     * <p>Stateless apart from its model, which lives in its host. Used only on the event loop
     * thread.</p>
     */
    private static final class ConfirmQuit implements TeaView<Boolean, ConfirmMsg> {

        /**
         * The width of the dialog box in columns.
         */
        private static final int WIDTH = 40;

        /**
         * The height of the dialog box in rows.
         */
        private static final int HEIGHT = 5;

        /**
         * Creates the dialog.
         */
        private ConfirmQuit() {
        }

        /**
         * Starts unconfirmed.
         *
         * @param context the handle of this stay; never {@code null}
         * @return {@code false} without a command; never {@code null}
         */
        @Override
        @NonBlocking
        @NotNull
        public Next<Boolean> init(@NotNull final ViewContext context) {
            return Next.of(false);
        }

        /**
         * Turns {@code y} into {@link ConfirmMsg.Yes} and every other key into
         * {@link ConfirmMsg.No}; ignores everything else.
         *
         * @param model whether the user confirmed; never {@code null}
         * @param msg   the message; never {@code null}
         * @return the route of the message; never {@code null}
         */
        @Override
        @NonBlocking
        @NotNull
        public Route<ConfirmMsg> route(@NotNull final Boolean model, @NotNull final Msg msg) {
            if (msg instanceof Msg.Input(KeyEvent.CharKey(int codePoint, Modifiers modifiers))
                    && codePoint == 'y' && modifiers.isNone()) {
                return Route.update(new ConfirmMsg.Yes());
            }
            if (msg instanceof Msg.Input(KeyEvent otherKey)) {
                return Route.update(new ConfirmMsg.No());
            }
            return Route.ignore();
        }

        /**
         * Closes the dialog; quits the application if the user confirmed.
         *
         * @param model whether the user confirmed; never {@code null}
         * @param msg   the answer; never {@code null}
         * @return a closing transition; never {@code null}
         */
        @Override
        @NonBlocking
        @Contract(pure = true)
        @NotNull
        public Next<Boolean> update(@NotNull final Boolean model, @NotNull final ConfirmMsg msg) {
            return switch (msg) {
                case ConfirmMsg.Yes yes -> Next.closing(true, Cmd.quit());
                case ConfirmMsg.No no -> Next.closing(false);
            };
        }

        /**
         * Draws the framed question centered over the counter.
         *
         * @param model  whether the user confirmed; never {@code null}
         * @param screen the buffer to draw into; never {@code null}
         */
        @Override
        @NonBlocking
        public void render(@NotNull final Boolean model, @NotNull final ScreenBuffer screen) {
            final Theme theme = AetherContext.current().theme();
            final Style base = theme.baseStyle();
            final Style border = base.withForeground(theme.error());
            final ScreenBuffer box = new ScreenBuffer(WIDTH, HEIGHT);
            box.fill(0, 0, WIDTH, HEIGHT, new Cell(" ", base));
            box.putString(0, 0, "+" + "-".repeat(WIDTH - 2) + "+", border);
            box.putString(0, HEIGHT - 1, "+" + "-".repeat(WIDTH - 2) + "+", border);
            for (int row = 1; row < HEIGHT - 1; row++) {
                box.putString(0, row, "|", border);
                box.putString(WIDTH - 1, row, "|", border);
            }
            final String question = "Quit? y = yes, any other key = no";
            box.putString(Layout.offset(WIDTH, TextWidth.of(question), Align.CENTER), 2, question, base.withBold(true));
            Layout.drawCentered(screen, box.toFrame());
        }

        /**
         * Returns {@code false}: the counter stays visible behind the dialog.
         *
         * @return {@code false}
         */
        @Override
        @Contract(pure = true)
        public boolean isOpaque() {
            return false;
        }
    }
}
