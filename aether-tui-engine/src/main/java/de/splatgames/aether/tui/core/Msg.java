package de.splatgames.aether.tui.core;

import de.splatgames.aether.tui.input.InputEvent;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * A message the event loop delivers to {@link Program#update(Msg)}.
 *
 * <p>Everything that happens to a running application reaches it as a message: a key press, a
 * mouse action, a paste, a terminal resize, the result of background work, a timer tick, or any
 * value another thread hands to {@link EventLoop#post(Msg)}. The program handles messages one at
 * a time on the event loop thread and answers each with a {@link Cmd}.</p>
 *
 * <h2>Open by Design</h2>
 * <p>{@code Msg} is deliberately not sealed. Applications declare their own message types - as a
 * rule a sealed interface extending {@code Msg} with records as its cases - so that their
 * {@code update} can switch over them exhaustively. The framework itself contributes one case,
 * {@link Input}, which carries every terminal input event.</p>
 *
 * <h2>Message Sources - Quick Reference</h2>
 * <ul>
 *   <li>{@link Input} - produced by the event loop for key, mouse and paste input and for every
 *       size change it detects, starting with the initial size;</li>
 *   <li>application messages returned by the mapping functions of {@link Cmd#run},
 *       {@link Cmd#tick} and {@link Cmd#every};</li>
 *   <li>application messages posted from any thread through {@link EventLoop#post(Msg)}.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Messages cross threads: a message created by a background thread is processed on the event
 * loop thread. Immutable implementations, such as records of immutable values, need no further
 * care. {@link Input} is immutable.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * sealed interface CounterMsg extends Msg {
 *     record Increment() implements CounterMsg { }
 *     record Loaded(int value) implements CounterMsg { }
 * }
 *
 * final class Counter implements Program {
 *     private int value;
 *
 *     @Override
 *     public Cmd update(Msg msg) {
 *         switch (msg) {
 *             case CounterMsg.Increment increment -> value++;
 *             case CounterMsg.Loaded(int loaded) -> value = loaded;
 *             case Msg.Input(KeyEvent.CharKey(int codePoint, Modifiers modifiers))
 *                     when codePoint == 'q' -> {
 *                 return Cmd.quit();
 *             }
 *             default -> { }
 *         }
 *         return Cmd.none();
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         screen.putString(0, 0, "value: " + value, Style.DEFAULT);
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Program#update(Msg)
 * @see EventLoop#post(Msg)
 * @since 0.1.0
 */
public interface Msg {

    /**
     * A terminal input event: a key press, a mouse action, a paste or a size change.
     *
     * <p>The event loop wraps every event its input reader decodes in an {@code Input} message.
     * Size changes arrive as {@code Input} of a
     * {@link de.splatgames.aether.tui.input.ResizeEvent}; the first message a program receives is
     * always the initial size. An {@code Input} that an application posts itself is delivered
     * like any other message: posting a {@code ResizeEvent} does not change the size of the
     * screen buffer the loop renders into.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * Msg msg = new Msg.Input(new KeyEvent.CharKey('c', Modifiers.CONTROL));
     * if (msg instanceof Msg.Input(ResizeEvent(int columns, int rows))) {
     *     // lay out for columns x rows
     * }
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @param event the input event; must not be {@code null}
     * @author Erik Pförtner
     */
    record Input(@NotNull InputEvent event) implements Msg {

        /**
         * Validates the event.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * Msg.Input resize = new Msg.Input(new ResizeEvent(80, 24));
         * }</pre>
         *
         * @param event the input event; must not be {@code null}
         * @throws NullPointerException if {@code event} is {@code null}
         */
        public Input {
            Objects.requireNonNull(event, "event");
        }
    }
}
