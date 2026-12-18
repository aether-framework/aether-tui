package de.splatgames.aether.tui.examples;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Color;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Keymap;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.view.ViewStack;
import de.splatgames.aether.tui.widgets.Spinner;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Four {@link Spinner}s on one screen: the built-in frame sets, color transitions, a background job
 * and suspension while another view covers them.
 *
 * <p>The demo shows the spinner in a real terminal:</p>
 * <ul>
 *   <li>three spinners run the built-in sets {@link Spinner.Frames#DOTS}, {@link Spinner.Frames#LINE}
 *       and {@link Spinner.Frames#ELLIPSIS} side by side, each at its own interval; Space stops and
 *       starts them, and a stopped spinner keeps showing its frame;</li>
 *   <li>{@code g}, {@code r} and {@code a} blend the three smoothly to the theme's success, error or
 *       accent color over 600 ms;</li>
 *   <li>{@code w} starts a simulated three-second job in a background thread with a fourth spinner;
 *       when the result arrives, that spinner blends to the success color and the label shows the
 *       result;</li>
 *   <li>{@code d} opens a view that covers the screen; the spinners below are suspended and continue
 *       where they stood when any key closes the cover again;</li>
 *   <li>{@code q}, Ctrl+C and Esc quit.</li>
 * </ul>
 *
 * <h2>Running</h2>
 * <p>Build with {@code mvn -B clean verify}, then run from the repository root in a real
 * terminal:</p>
 * <pre>{@code
 * CP=aether-tui-terminal/target/classes:aether-tui-engine/target/classes
 * CP=$CP:aether-tui-api/target/classes:aether-tui-widgets/target/classes:aether-tui-examples/target/classes
 * java --enable-native-access=ALL-UNNAMED -cp "$CP" de.splatgames.aether.tui.examples.SpinnerDemo
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Spinner
 * @see Spinner.Frames
 * @since 0.1.0
 */
public final class SpinnerDemo {

    /**
     * The duration of the color transitions bound to {@code g}, {@code r} and {@code a}.
     */
    @NotNull
    private static final Duration COLOR_TRANSITION = Duration.ofMillis(600);

    /**
     * The duration of the transition of the job spinner when the job has finished.
     */
    @NotNull
    private static final Duration JOB_TRANSITION = Duration.ofMillis(400);

    /**
     * The simulated running time of the background job, in milliseconds.
     */
    private static final long JOB_MILLIS = 3000;

    /**
     * The column the spinners start at.
     */
    private static final int MARGIN = 2;

    /**
     * Prevents instantiation; the demo is only reachable through {@link #main(String[])}.
     */
    private SpinnerDemo() {
    }

    /**
     * Runs the demo until {@code q}, Ctrl+C, Esc or end of input.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * SpinnerDemo.main(new String[0]);
     * }</pre>
     *
     * @param args ignored
     * @throws IOException if standard input or output is not a terminal, or terminal I/O fails
     */
    @Blocking
    public static void main(@NotNull final String[] args) throws IOException {
        final ViewStack stack = new ViewStack();
        stack.push(new MainView());
        try (Terminal terminal = Terminal.open();
             EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(stack);
        }
    }

    /**
     * The result of the simulated background job.
     *
     * @param result the text shown next to the job spinner; never {@code null}
     */
    private record JobDone(@NotNull String result) implements Msg {

        /**
         * Validates the component.
         *
         * @param result the text shown next to the job spinner; must not be {@code null}
         * @throws NullPointerException if {@code result} is {@code null}; the message is {@code "result"}
         */
        private JobDone {
            Objects.requireNonNull(result, "result");
        }
    }

    /**
     * The main view: the four spinners with their labels, a title and a help line.
     *
     * <p>Mutated only by the view stack, on the event loop thread.</p>
     */
    private static final class MainView implements View {

        /**
         * The spinner running the braille dots.
         */
        @NotNull
        private final Spinner dots = new Spinner(Spinner.Frames.DOTS);

        /**
         * The spinner running the ASCII line.
         */
        @NotNull
        private final Spinner line = new Spinner(Spinner.Frames.LINE);

        /**
         * The spinner running the growing dots.
         */
        @NotNull
        private final Spinner ellipsis = new Spinner(Spinner.Frames.ELLIPSIS);

        /**
         * The spinner of the background job; started only by {@code w}.
         */
        @NotNull
        private final Spinner job = new Spinner(Spinner.Frames.DOTS);

        /**
         * The key bindings, checked before the spinners see a message.
         */
        @NotNull
        private final Keymap<Supplier<Cmd>> keymap = new Keymap<>();

        /**
         * The handle of the current stay; {@code null} before the view was entered.
         */
        @Nullable
        private ViewContext context;

        /**
         * The label of the job spinner.
         */
        @NotNull
        private String jobStatus = "job: press w to start";

        /**
         * Creates the view and binds its keys.
         */
        private MainView() {
            this.keymap.bind(new KeyEvent.CharKey(' ', Modifiers.NONE), "start or stop", this::toggle);
            this.keymap.bind(new KeyEvent.CharKey('g', Modifiers.NONE), "blend to success",
                    () -> blendTo(Theme::success));
            this.keymap.bind(new KeyEvent.CharKey('r', Modifiers.NONE), "blend to error",
                    () -> blendTo(Theme::error));
            this.keymap.bind(new KeyEvent.CharKey('a', Modifiers.NONE), "blend to accent",
                    () -> blendTo(Theme::accent));
            this.keymap.bind(new KeyEvent.CharKey('w', Modifiers.NONE), "run a job", this::runJob);
            this.keymap.bind(new KeyEvent.CharKey('d', Modifiers.NONE), "cover", this::cover);
            this.keymap.bind(new KeyEvent.CharKey('q', Modifiers.NONE), "quit", Cmd::quit);
            this.keymap.bind(new KeyEvent.CharKey('c', Modifiers.CONTROL), "quit", Cmd::quit);
            this.keymap.bind(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.NONE), "quit",
                    Cmd::quit);
        }

        /**
         * Returns the three spinners Space and the color keys act on.
         *
         * @return the dots, line and ellipsis spinners; never {@code null}
         */
        @NotNull
        private List<Spinner> showcase() {
            return List.of(this.dots, this.line, this.ellipsis);
        }

        /**
         * Returns all four spinners, for the lifecycle callbacks and message delivery.
         *
         * @return the three showcase spinners and the job spinner; never {@code null}
         */
        @NotNull
        private List<Spinner> all() {
            return List.of(this.dots, this.line, this.ellipsis, this.job);
        }

        /**
         * Stops the three showcase spinners if they run, otherwise starts them.
         *
         * @return the first ticks of the started spinners, or {@link Cmd#none()}; never {@code null}
         */
        @NotNull
        private Cmd toggle() {
            if (this.dots.isRunning()) {
                showcase().forEach(Spinner::stop);
                return Cmd.none();
            }
            return Cmd.batch(showcase().stream().map(Spinner::start).toList());
        }

        /**
         * Blends the three showcase spinners to a color of the current theme.
         *
         * @param color picks the target foreground from the theme; must not be {@code null}
         * @return {@link Cmd#none()}: the running tick chains carry the transition; never {@code null}
         */
        @NotNull
        private Cmd blendTo(@NotNull final Function<Theme, Color> color) {
            final Theme theme = AetherContext.current().theme();
            final Style target = theme.baseStyle().withForeground(color.apply(theme));
            for (final Spinner spinner : showcase()) {
                spinner.transitionTo(target, COLOR_TRANSITION);
            }
            return Cmd.none();
        }

        /**
         * Starts the job spinner and the simulated background job.
         *
         * @return the job spinner's first tick together with the background work; never {@code null}
         */
        @NotNull
        private Cmd runJob() {
            final Theme theme = AetherContext.current().theme();
            this.job.setStyle(theme.baseStyle().withForeground(theme.accent()));
            this.jobStatus = "job: running for " + JOB_MILLIS / 1000 + " seconds";
            return Cmd.batch(this.job.start(), Cmd.run(() -> {
                Thread.sleep(JOB_MILLIS);
                return "done";
            }, JobDone::new, failure -> new JobDone("failed")));
        }

        /**
         * Pushes the cover view, which suspends this view and its spinners.
         *
         * @return {@link Cmd#none()}; the stack collects the callback commands itself; never {@code null}
         */
        @NotNull
        private Cmd cover() {
            final ViewContext current = this.context;
            if (current != null) {
                current.stack().push(new CoverView());
            }
            return Cmd.none();
        }

        /**
         * Remembers the stay and starts the three showcase spinners.
         *
         * @param context the handle of this stay; never {@code null}
         * @return the first ticks of the three spinners; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onEnter(@NotNull final ViewContext context) {
            this.context = context;
            return Cmd.batch(showcase().stream().map(Spinner::start).toList());
        }

        /**
         * Suspends all spinners while the cover view is on top.
         *
         * @return {@link Cmd#none()}; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onSuspend() {
            all().forEach(Spinner::suspend);
            return Cmd.none();
        }

        /**
         * Resumes all spinners; only the running ones schedule a tick.
         *
         * @return the next ticks of the running spinners; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onResume() {
            return Cmd.batch(all().stream().map(Spinner::resume).toList());
        }

        /**
         * Stops all spinners and ends their suspension, in case the view is exited while covered.
         *
         * @return the results of resuming the stopped spinners, which schedule nothing; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onExit() {
            all().forEach(Spinner::stop);
            return Cmd.batch(all().stream().map(Spinner::resume).toList());
        }

        /**
         * Checks the key bindings, then handles the job result, then offers the message to each
         * spinner.
         *
         * @param msg the message; never {@code null}
         * @return the result of the binding, the job result or the spinner that consumed the message;
         *         {@link DispatchResult#ignored()} otherwise; never {@code null}
         */
        @Override
        @NotNull
        public DispatchResult handle(@NotNull final Msg msg) {
            if (msg instanceof Msg.Input(KeyEvent key)) {
                return Keymap.dispatch(this.keymap, key);
            }
            if (msg instanceof JobDone(String result)) {
                final Theme theme = AetherContext.current().theme();
                this.job.transitionTo(theme.baseStyle().withForeground(theme.success()), JOB_TRANSITION);
                this.jobStatus = "job: " + result;
                return DispatchResult.consumed();
            }
            for (final Spinner spinner : all()) {
                final DispatchResult result = spinner.handle(msg);
                if (result.isConsumed()) {
                    return result;
                }
            }
            return DispatchResult.ignored();
        }

        /**
         * Draws the title, one row per spinner with its label, and the help line.
         *
         * <p>Rows that do not fit on a small screen are left out.</p>
         *
         * @param screen the buffer to draw into; never {@code null}
         */
        @Override
        public void render(@NotNull final ScreenBuffer screen) {
            final Theme theme = AetherContext.current().theme();
            final Style base = theme.baseStyle();
            screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", base));
            screen.putString(MARGIN, 0, "Aether TUI spinner demo", base.withForeground(theme.accent()).withBold(true));
            drawSpinner(screen, theme, 2, this.dots, "dots (80 ms)");
            drawSpinner(screen, theme, 3, this.line, "line (130 ms)");
            drawSpinner(screen, theme, 4, this.ellipsis, "ellipsis (400 ms)");
            drawSpinner(screen, theme, 6, this.job, this.jobStatus);
            screen.putString(MARGIN, 8, "Space start/stop   g/r/a blend color   w run job   d cover   q quit",
                    base.withDim(true));
        }

        /**
         * Draws one spinner and its label on a row, if the row lies on the screen.
         *
         * @param screen  the buffer to draw into; must not be {@code null}
         * @param theme   the theme to draw with; must not be {@code null}
         * @param row     the row of the spinner and its label
         * @param spinner the spinner; must not be {@code null}
         * @param label   the text after the spinner; must not be {@code null}
         */
        private static void drawSpinner(@NotNull final ScreenBuffer screen, @NotNull final Theme theme, final int row,
                                        @NotNull final Spinner spinner, @NotNull final String label) {
            if (row >= screen.height()) {
                return;
            }
            final int width = spinner.frames().width();
            final int visible = Math.max(0, Math.min(width, screen.width() - MARGIN));
            spinner.render(screen, new Region(MARGIN, row, visible, 1), theme);
            screen.putString(MARGIN + width + 1, row, label, theme.baseStyle());
        }
    }

    /**
     * An opaque, modal view covering the main view; any key closes it.
     *
     * <p>Mutated only by the view stack, on the event loop thread.</p>
     */
    private static final class CoverView implements View {

        /**
         * The line shown in the middle of the screen.
         */
        @NotNull
        private static final String TEXT = "covered - the spinners below are suspended; any key returns";

        /**
         * The handle of the current stay; {@code null} before the view was entered.
         */
        @Nullable
        private ViewContext context;

        /**
         * Creates the cover view.
         */
        private CoverView() {
        }

        /**
         * Remembers the stay so a key can close the view.
         *
         * @param context the handle of this stay; never {@code null}
         * @return {@link Cmd#none()}; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onEnter(@NotNull final ViewContext context) {
            this.context = context;
            return Cmd.none();
        }

        /**
         * Closes the view on any key.
         *
         * @param msg the message; never {@code null}
         * @return {@link DispatchResult#consumed()} for a key, {@link DispatchResult#ignored()} otherwise;
         *         never {@code null}
         */
        @Override
        @NotNull
        public DispatchResult handle(@NotNull final Msg msg) {
            final ViewContext current = this.context;
            if (msg instanceof Msg.Input(KeyEvent key) && current != null) {
                current.close();
                return DispatchResult.consumed();
            }
            return DispatchResult.ignored();
        }

        /**
         * Fills the screen and draws the text centered.
         *
         * @param screen the buffer to draw into; never {@code null}
         */
        @Override
        public void render(@NotNull final ScreenBuffer screen) {
            final Theme theme = AetherContext.current().theme();
            screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", theme.baseStyle()));
            if (screen.height() > 0) {
                screen.putString(Math.max(0, (screen.width() - TEXT.length()) / 2), screen.height() / 2, TEXT,
                        theme.baseStyle().withBold(true));
            }
        }
    }
}
