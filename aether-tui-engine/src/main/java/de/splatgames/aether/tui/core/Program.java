package de.splatgames.aether.tui.core;

import de.splatgames.aether.tui.render.ScreenBuffer;
import org.jetbrains.annotations.NotNull;

/**
 * The application an {@link EventLoop} runs: it starts, reacts to messages and draws itself.
 *
 * <p>A program owns its state and changes it only in {@link #update(Msg)}. The event loop calls
 * {@link #init()} once, then {@link #update(Msg)} for every message, and {@link #render(ScreenBuffer)}
 * whenever one or more messages have been handled. Side effects are not performed by the program
 * but described as {@link Cmd}s that the loop executes.</p>
 *
 * <h2>Call Sequence</h2>
 * <ol>
 *   <li>{@link #init()} - once, first; its command is executed immediately.</li>
 *   <li>{@link #update(Msg)} with {@code Msg.Input(ResizeEvent)} of the terminal's size - always
 *       the first message, before any message posted to the loop.</li>
 *   <li>{@link #render(ScreenBuffer)} - the first frame, painted in full.</li>
 *   <li>Then repeatedly: one or more {@code update} calls, each command executed right after its
 *       {@code update}, followed by one {@code render}.</li>
 * </ol>
 * <p>After a {@link Cmd#quit()} has been executed, the program is not called again.</p>
 *
 * <h2>Rendering</h2>
 * <p>Rendering is immediate mode: {@code render} draws the complete screen from the current state
 * every time, into a buffer that the loop has cleared beforehand. The loop compares the result
 * with the frame the terminal shows and writes only the difference.</p>
 *
 * <h2>Failures</h2>
 * <p>An exception thrown by any of the three methods, or a {@code null} command, ends the event
 * loop: the terminal is restored and {@link EventLoop#run(Program)} throws that exception.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>All three methods are called on the event loop thread only, never concurrently with each
 * other, and with the loop's {@link AetherContext} bound. Implementations need no synchronization
 * as long as their state is changed only from these methods. Other threads communicate with the
 * program by {@linkplain EventLoop#post(Msg) posting messages}.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * final class Clock implements Program {
 *     record Second(Instant at) implements Msg { }
 *
 *     private Instant now = Instant.EPOCH;
 *     private int width;
 *
 *     @Override
 *     public Cmd init() {
 *         return Cmd.every(Duration.ofSeconds(1), Second::new);
 *     }
 *
 *     @Override
 *     public Cmd update(Msg msg) {
 *         return switch (msg) {
 *             case Second(Instant at) -> {
 *                 now = at;
 *                 yield Cmd.every(Duration.ofSeconds(1), Second::new);
 *             }
 *             case Msg.Input(ResizeEvent(int columns, int rows)) -> {
 *                 width = columns;
 *                 yield Cmd.none();
 *             }
 *             case Msg.Input(KeyEvent.CharKey(int codePoint, Modifiers modifiers))
 *                     when codePoint == 'q' -> Cmd.quit();
 *             default -> Cmd.none();
 *         };
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         Theme theme = AetherContext.current().theme();
 *         String text = now.toString();
 *         screen.putString(Math.max(0, (width - text.length()) / 2), 0, text, theme.baseStyle());
 *     }
 * }
 *
 * try (Terminal terminal = Terminal.open();
 *      EventLoop loop = EventLoop.builder(terminal).build()) {
 *     loop.run(new Clock());
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see EventLoop
 * @see Cmd
 * @see Msg
 * @since 0.1.0
 */
public interface Program {

    /**
     * Returns the command to execute when the program starts.
     *
     * <p>Called exactly once, before any message is delivered. The terminal is already in raw
     * mode and on the alternate screen, but the initial size has not been delivered yet. The
     * default returns {@link Cmd#none()}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd init() {
     *     return Cmd.run(() -> Files.readAllLines(history), Loaded::new, Failed::new);
     * }
     * }</pre>
     *
     * @return the initial command; must not be {@code null}
     */
    @NotNull
    default Cmd init() {
        return Cmd.none();
    }

    /**
     * Handles one message and returns the command it causes.
     *
     * <p>Called once per delivered message, on the event loop thread. The method should return
     * quickly: until it does, no other message is handled and nothing is drawn. Blocking work
     * belongs in {@link Cmd#run}. Messages posted from inside {@code update} are handled in a
     * later call, never re-entrantly.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd update(Msg msg) {
     *     if (msg instanceof Msg.Input(KeyEvent.CharKey(int codePoint, Modifiers modifiers))
     *             && codePoint == '+') {
     *         count++;
     *     }
     *     return Cmd.none();
     * }
     * }</pre>
     *
     * @param msg the message; never {@code null}
     * @return the command to execute; must not be {@code null} - return {@link Cmd#none()} for
     *         nothing
     */
    @NotNull
    Cmd update(@NotNull final Msg msg);

    /**
     * Draws the complete screen for the current state.
     *
     * <p>{@code screen} has the terminal's current size ({@code columns x rows}, possibly
     * {@code 0 x 0}), every cell is {@link de.splatgames.aether.tui.render.Cell#BLANK} and the
     * cursor is hidden. Show a text cursor with {@link ScreenBuffer#setCursor}. The buffer is
     * reused by the loop, so the reference is valid only during this call and must not be
     * kept.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public void render(ScreenBuffer screen) {
     *     Theme theme = AetherContext.current().theme();
     *     screen.putString(0, 0, "count: " + count, theme.baseStyle());
     * }
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Called at most once per batch of handled messages. Drawing the whole screen is cheap;
     * only changed cells reach the terminal.</p>
     *
     * @param screen the cleared buffer to draw into; never {@code null}
     */
    void render(@NotNull final ScreenBuffer screen);
}
