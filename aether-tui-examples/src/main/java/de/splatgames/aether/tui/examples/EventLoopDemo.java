package de.splatgames.aether.tui.examples;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.Terminal;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * A small interactive application on the {@link EventLoop}: a counter, a spinner, background
 * work, mouse modes and resize handling.
 *
 * <p>The demo implements {@link Program} and shows each part of the runtime once:</p>
 * <ul>
 *   <li>{@code +} and {@code -} change a counter - plain {@code update} and {@code render};</li>
 *   <li>a spinner advances every 100 milliseconds with {@link Cmd#every(Duration, java.util.function.Function)};
 *       {@code space} pauses it by not re-issuing the tick and resumes it by issuing one again;</li>
 *   <li>{@code r} starts {@link Cmd#run} work that sleeps for one second on a background virtual
 *       thread and reports {@code done} (or {@code failed}) as a message;</li>
 *   <li>{@code m} cycles through the {@link MouseMode}s; the last mouse event is shown;</li>
 *   <li>the size shown is the latest {@link ResizeEvent}; resize the window to see it change;</li>
 *   <li>colors come from {@link AetherContext#current()}'s theme;</li>
 *   <li>{@code q} or Ctrl+C quits with {@link Cmd#quit()}.</li>
 * </ul>
 * <p>Pasted text is shown by its length. The terminal is restored when the demo ends, also if it
 * fails.</p>
 *
 * <h2>Running</h2>
 * <p>Build with {@code mvn -B clean verify}, then run from the repository root in a real
 * terminal:</p>
 * <pre>{@code
 * java --enable-native-access=ALL-UNNAMED \
 *      -cp aether-tui-terminal/target/classes:aether-tui-engine/target/classes:aether-tui-examples/target/classes \
 *      de.splatgames.aether.tui.examples.EventLoopDemo
 * }</pre>
 *
 * @author Erik Pförtner
 * @see EventLoop
 * @see Program
 * @see Cmd
 * @since 0.1.0
 */
public final class EventLoopDemo implements Program {

    /**
     * The interval of the spinner's aligned tick.
     */
    @NotNull
    private static final Duration SPIN_INTERVAL = Duration.ofMillis(100);

    /**
     * The spinner's frames, shown in order and repeated; never modified.
     */
    @NotNull
    private static final String[] SPINNER = {"|", "/", "-", "\\"};

    /**
     * Formats the time of the last spinner tick, to tenths of a second, so that the screen shows
     * the tick times the event loop delivers.
     */
    @NotNull
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss.S");

    /**
     * The demo's own messages.
     *
     * <p>Sealed and private: only the commands this demo issues produce them, and
     * {@link EventLoopDemo#update(Msg)} matches each case by its record pattern.</p>
     */
    private sealed interface DemoMsg extends Msg {

        /**
         * A spinner tick, produced by the demo's {@link Cmd#every(Duration, java.util.function.Function)}.
         *
         * @param at the time the tick fired; never {@code null}
         */
        record Spin(@NotNull Instant at) implements DemoMsg {
        }

        /**
         * The result of background work that completed normally.
         *
         * @param result the value the work returned; {@code "done"} for the demo's work
         */
        record WorkDone(@NotNull String result) implements DemoMsg {
        }

        /**
         * The exception thrown by background work that did not complete normally.
         *
         * @param cause the exception the work threw; never {@code null}
         */
        record WorkFailed(@NotNull Exception cause) implements DemoMsg {
        }
    }

    /**
     * The value that {@code +} and {@code -} change; may be negative.
     */
    private int counter;

    /**
     * The index into {@link #SPINNER} of the frame shown, {@code 0} to {@code SPINNER.length - 1}.
     */
    private int spinnerFrame;

    /**
     * Whether {@code space} has paused the spinner.
     */
    private boolean paused;

    /**
     * Whether a spinner tick has been issued and not delivered yet.
     *
     * <p>Resuming issues a new tick only when this is {@code false}; otherwise pausing and
     * resuming within one interval would leave two ticks pending, each re-issuing itself, and the
     * spinner would advance twice per interval.</p>
     */
    private boolean spinScheduled;

    /**
     * The time the last spinner tick that advanced the spinner fired; the epoch before the first.
     */
    @NotNull
    private Instant lastSpin = Instant.EPOCH;

    /**
     * The number of {@code r} commands whose outcome has not been delivered yet.
     */
    private int runningWork;

    /**
     * The text shown for the background work: {@code idle}, {@code working...}, the result or the
     * failure.
     */
    @NotNull
    private String workStatus = "idle";

    /**
     * The mouse mode last requested with {@code m}; mouse reporting starts off.
     */
    @NotNull
    private MouseMode mouseMode = MouseMode.OFF;

    /**
     * A description of the last mouse event, or {@code none}.
     */
    @NotNull
    private String lastMouse = "none";

    /**
     * The length of the last paste in code points, as text, or {@code none}.
     */
    @NotNull
    private String lastPaste = "none";

    /**
     * The latest terminal size; {@code 0 x 0} until the loop delivers the initial size.
     */
    @NotNull
    private ResizeEvent size = new ResizeEvent(0, 0);

    /**
     * Creates the demo in its initial state: counter 0, spinner running, mouse reporting off.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * try (Terminal terminal = Terminal.open();
     *      EventLoop loop = EventLoop.builder(terminal).build()) {
     *     loop.run(new EventLoopDemo());
     * }
     * }</pre>
     */
    public EventLoopDemo() {
    }

    /**
     * Runs the demo until {@code q}, Ctrl+C or end of input.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * EventLoopDemo.main(new String[0]);
     * }</pre>
     *
     * @param args ignored
     * @throws IOException if standard input or output is not a terminal, or terminal I/O fails
     */
    @Blocking
    public static void main(@NotNull final String[] args) throws IOException {
        try (Terminal terminal = Terminal.open();
             EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(new EventLoopDemo());
        }
    }

    /**
     * Starts the spinner.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd first = new EventLoopDemo().init();   // an aligned 100 ms tick
     * }</pre>
     *
     * @return the first spinner tick; never {@code null}
     */
    @Override
    @NotNull
    public Cmd init() {
        this.spinScheduled = true;
        return Cmd.every(SPIN_INTERVAL, DemoMsg.Spin::new);
    }

    /**
     * Applies one message to the demo's state.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * EventLoopDemo demo = new EventLoopDemo();
     * Cmd cmd = demo.update(new Msg.Input(new KeyEvent.CharKey('q', Modifiers.NONE)));   // Cmd.quit()
     * }</pre>
     *
     * @param msg the message; never {@code null}
     * @return the command the message causes; never {@code null}
     */
    @Override
    @NotNull
    public Cmd update(@NotNull final Msg msg) {
        return switch (msg) {
            case DemoMsg.Spin(Instant at) -> spin(at);
            case DemoMsg.WorkDone(String result) -> {
                this.runningWork--;
                this.workStatus = result;
                yield Cmd.none();
            }
            case DemoMsg.WorkFailed(Exception cause) -> {
                this.runningWork--;
                this.workStatus = "failed: " + cause;
                yield Cmd.none();
            }
            case Msg.Input(ResizeEvent resize) -> {
                this.size = resize;
                yield Cmd.none();
            }
            case Msg.Input(MouseEvent mouse) -> {
                this.lastMouse = mouse.action() + " " + mouse.button() + " at " + mouse.x() + "," + mouse.y();
                yield Cmd.none();
            }
            case Msg.Input(PasteEvent paste) -> {
                this.lastPaste = paste.text().codePointCount(0, paste.text().length()) + " characters";
                yield Cmd.none();
            }
            case Msg.Input(KeyEvent key) -> key(key);
            default -> Cmd.none();
        };
    }

    /**
     * Handles a spinner tick: advances the spinner and issues the next tick, unless paused.
     *
     * <p>A tick that arrives while paused is consumed without issuing another, which is what stops
     * the animation; {@link #key(KeyEvent)} issues a fresh tick on resume.</p>
     *
     * @param at the time the tick fired; must not be {@code null}
     * @return the next aligned tick, or {@link Cmd#none()} while paused; never {@code null}
     */
    @NotNull
    private Cmd spin(@NotNull final Instant at) {
        this.spinScheduled = false;
        if (this.paused) {
            return Cmd.none();
        }
        this.spinnerFrame = (this.spinnerFrame + 1) % SPINNER.length;
        this.lastSpin = at;
        this.spinScheduled = true;
        return Cmd.every(SPIN_INTERVAL, DemoMsg.Spin::new);
    }

    /**
     * Handles a key press.
     *
     * <p>Only character keys are bound. With Control held, only {@code c} does something (quit);
     * without it, {@code q} quits, {@code +} and {@code -} change the counter, {@code space}
     * toggles the spinner, {@code r} starts background work and {@code m} switches to the next
     * {@link MouseMode}. Every other key is ignored.</p>
     *
     * @param key the key event; must not be {@code null}
     * @return the command the key causes; never {@code null}
     */
    @NotNull
    private Cmd key(@NotNull final KeyEvent key) {
        if (!(key instanceof KeyEvent.CharKey(int codePoint, Modifiers modifiers))) {
            return Cmd.none();
        }
        if (modifiers.control()) {
            return codePoint == 'c' ? Cmd.quit() : Cmd.none();
        }
        switch (codePoint) {
            case 'q' -> {
                return Cmd.quit();
            }
            case '+' -> this.counter++;
            case '-' -> this.counter--;
            case ' ' -> {
                this.paused = !this.paused;
                if (!this.paused && !this.spinScheduled) {
                    this.spinScheduled = true;
                    return Cmd.every(SPIN_INTERVAL, DemoMsg.Spin::new);
                }
            }
            case 'r' -> {
                this.runningWork++;
                this.workStatus = "working...";
                return Cmd.run(() -> {
                    Thread.sleep(Duration.ofSeconds(1));
                    return "done";
                }, DemoMsg.WorkDone::new, DemoMsg.WorkFailed::new);
            }
            case 'm' -> {
                final MouseMode[] modes = MouseMode.values();
                this.mouseMode = modes[(List.of(modes).indexOf(this.mouseMode) + 1) % modes.length];
                return Cmd.mouseMode(this.mouseMode);
            }
            default -> {
            }
        }
        return Cmd.none();
    }

    /**
     * Draws the demo screen with the theme of the current {@link AetherContext}.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * AetherContext context = new AetherContext(new TerminalCapabilities(ColorDepth.TRUE_COLOR), Theme.dark());
     * EventLoopDemo demo = new EventLoopDemo();
     * context.run(() -> demo.render(new ScreenBuffer(80, 12)));
     * }</pre>
     *
     * @param screen the cleared buffer to draw into; never {@code null}
     */
    @Override
    public void render(@NotNull final ScreenBuffer screen) {
        final Theme theme = AetherContext.current().theme();
        final Style base = theme.baseStyle();
        final Style label = base.withForeground(theme.accent());
        screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", base));

        screen.putString(2, 1, "Aether TUI event loop demo", label.withBold(true));
        line(screen, 3, label, "counter", Integer.toString(this.counter), base);
        line(screen, 4, label, "spinner", (this.paused ? "paused " : SPINNER[this.spinnerFrame] + " ")
                + LocalTime.ofInstant(this.lastSpin, ZoneId.systemDefault()).format(CLOCK), base);
        line(screen, 5, label, "work", this.workStatus + (this.runningWork > 0 ? " (" + this.runningWork + " running)"
                : ""),
                this.workStatus.startsWith("failed") ? base.withForeground(theme.error())
                        : this.workStatus.equals("done") ? base.withForeground(theme.success()) : base);
        line(screen, 6, label, "mouse mode", this.mouseMode.toString(), base);
        line(screen, 7, label, "last mouse", this.lastMouse, base);
        line(screen, 8, label, "last paste", this.lastPaste, base);
        line(screen, 9, label, "size", this.size.columns() + " x " + this.size.rows(), base);

        screen.putString(2, 11, "+/- count   space pause   r run work   m mouse mode   q or Ctrl+C quit",
                base.withDim(true));
    }

    /**
     * Draws one labeled line: the name followed by a colon at column 2, the value from column 15.
     *
     * <p>The value starts one column after the label instead when the label is too long, so the
     * two never overlap.</p>
     *
     * @param screen     the buffer to draw into; must not be {@code null}
     * @param row        the row to draw on
     * @param labelStyle the style of the label; must not be {@code null}
     * @param name       the label text, without the colon; must not be {@code null}
     * @param value      the value text; must not be {@code null}
     * @param valueStyle the style of the value; must not be {@code null}
     */
    private static void line(@NotNull final ScreenBuffer screen, final int row, @NotNull final Style labelStyle,
                             @NotNull final String name, @NotNull final String value,
                             @NotNull final Style valueStyle) {
        final int column = screen.putString(2, row, name + ":", labelStyle);
        screen.putString(Math.max(column + 1, 15), row, value, valueStyle);
    }
}
