package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * The answer of a handler to one message: whether it handled the message and which command that
 * caused.
 *
 * <p>Every handler in the view layer - {@link View#handle}, {@link FocusRing#dispatch},
 * {@link Focusable#handleKey}, {@link HoverTracker#handle} and {@link Keymap#dispatch} - returns
 * a {@code DispatchResult}. It tells the caller two things at once: whether routing stops here,
 * and the {@link Cmd} the handling caused, which is the only way view code has side effects. The
 * command reaches the event loop through {@link ViewStack}.</p>
 *
 * <h2>Cases</h2>
 * <ul>
 *   <li>{@link Consumed} - the message was handled; routing stops and
 *       {@link Consumed#command()} is executed. {@link #consumed()} is the case without a
 *       command.</li>
 *   <li>{@link Ignored} - the message was not handled; routing continues with the next
 *       handler.</li>
 * </ul>
 * <p>The interface is sealed, so a {@code switch} over a result needs no {@code default}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Both cases are immutable records.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * @Override
 * public DispatchResult handle(Msg msg) {
 *     if (msg instanceof Msg.Input(KeyEvent.SpecialKey(KeyEvent.SpecialKeyType type, Modifiers modifiers))
 *             && type == KeyEvent.SpecialKeyType.ESCAPE) {
 *         context.close();
 *         return DispatchResult.consumed();
 *     }
 *     if (msg instanceof Saved saved) {
 *         status = "saved " + saved.name();
 *         return DispatchResult.consumed(Cmd.tick(Duration.ofSeconds(2), ClearStatus::new));
 *     }
 *     return DispatchResult.ignored();
 * }
 *
 * // A caller inspecting the result:
 * String outcome = switch (view.handle(msg)) {
 *     case DispatchResult.Consumed(Cmd command) -> "handled, then " + command;
 *     case DispatchResult.Ignored ignored -> "passed on";
 * };
 * }</pre>
 *
 * @author Erik Pförtner
 * @see View#handle(de.splatgames.aether.tui.core.Msg)
 * @see ViewStack
 * @since 0.1.0
 */
public sealed interface DispatchResult permits DispatchResult.Consumed, DispatchResult.Ignored {

    /**
     * Returns the result for a handled message that causes no command.
     *
     * <p>Every call returns the same instance, whose command is {@link Cmd#none()}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * count++;
     * return DispatchResult.consumed();
     * }</pre>
     *
     * @return the shared {@link Consumed} carrying {@link Cmd#none()}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    static DispatchResult consumed() {
        return Consumed.NONE;
    }

    /**
     * Returns the result for a handled message that causes a command.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * return DispatchResult.consumed(Cmd.run(() -> Files.readString(path), Loaded::new, Failed::new));
     * }</pre>
     *
     * @param command the command the handling caused; must not be {@code null}
     * @return a new {@link Consumed} carrying {@code command}; never {@code null}
     * @throws NullPointerException if {@code command} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static DispatchResult consumed(@NotNull final Cmd command) {
        return new Consumed(command);
    }

    /**
     * Returns the result for a message that was not handled.
     *
     * <p>Every call returns the same instance.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * return DispatchResult.ignored();   // let the next handler try
     * }</pre>
     *
     * @return the shared {@link Ignored} instance; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    static DispatchResult ignored() {
        return Ignored.INSTANCE;
    }

    /**
     * Returns whether the message was handled.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * DispatchResult shortcut = Keymap.dispatch(keymap, key);
     * if (shortcut.isConsumed()) {
     *     return shortcut;
     * }
     * }</pre>
     *
     * @return {@code true} for {@link Consumed}, {@code false} for {@link Ignored}
     */
    @Contract(pure = true)
    boolean isConsumed();

    /**
     * A handled message and the command its handling caused.
     *
     * <h2>Example</h2>
     * <pre>{@code
     * DispatchResult result = new DispatchResult.Consumed(Cmd.quit());
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @param command the command to execute; {@link Cmd#none()} for nothing; must not be
     *                {@code null}
     */
    record Consumed(@NotNull Cmd command) implements DispatchResult {

        /**
         * The instance {@link DispatchResult#consumed()} returns.
         *
         * <p>Handlers answer most messages without a command, so one shared instance saves an
         * allocation per handled key.</p>
         */
        @NotNull
        private static final Consumed NONE = new Consumed(Cmd.none());

        /**
         * Validates the command.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * DispatchResult.Consumed closing = new DispatchResult.Consumed(Cmd.none());
         * }</pre>
         *
         * @param command the command to execute; must not be {@code null}
         * @throws NullPointerException if {@code command} is {@code null}
         */
        public Consumed {
            Objects.requireNonNull(command, "command");
        }

        /**
         * Returns {@code true}: a consumed message was handled.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * new DispatchResult.Consumed(Cmd.none()).isConsumed();   // true
         * }</pre>
         *
         * @return {@code true}
         */
        @Override
        @Contract(pure = true)
        public boolean isConsumed() {
            return true;
        }
    }

    /**
     * A message that was not handled.
     *
     * <p>All instances are equal; {@link DispatchResult#ignored()} returns a shared one.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * boolean passedOn = DispatchResult.ignored() instanceof DispatchResult.Ignored;   // true
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     */
    record Ignored() implements DispatchResult {

        /**
         * The instance {@link DispatchResult#ignored()} returns.
         *
         * <p>A record without components has no state, so one shared instance serves every
         * call.</p>
         */
        @NotNull
        private static final Ignored INSTANCE = new Ignored();

        /**
         * Returns {@code false}: an ignored message was not handled.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * new DispatchResult.Ignored().isConsumed();   // false
         * }</pre>
         *
         * @return {@code false}
         */
        @Override
        @Contract(pure = true)
        public boolean isConsumed() {
            return false;
        }
    }
}
