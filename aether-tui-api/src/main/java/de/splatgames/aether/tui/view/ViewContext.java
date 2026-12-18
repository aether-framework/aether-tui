package de.splatgames.aether.tui.view;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

/**
 * The handle a view receives for one stay on a {@link ViewStack}.
 *
 * <p>Every push creates a new context and passes it to {@link View#onEnter(ViewContext)}. Through
 * it the view reaches its stack, closes itself, and reads the screen size. The context belongs to
 * exactly that stay: once the view has left the stack, {@link #isOnStack()} is {@code false} and
 * {@link #close()} does nothing, even if the same view instance has been pushed again in the
 * meantime - that stay has a context of its own.</p>
 *
 * <h2>Operations</h2>
 * <ul>
 *   <li>{@link #stack()}, {@link #view()} - the stack and the view of this stay;</li>
 *   <li>{@link #isOnStack()}, {@link #isTop()} - whether this stay is current and on top;</li>
 *   <li>{@link #close()} - remove the view of this stay from the stack;</li>
 *   <li>{@link #columns()}, {@link #rows()} - the latest screen size the stack received.</li>
 * </ul>
 * <p>Contexts are compared by identity.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Shares the confinement of its stack: use it only on the thread running the stack - in an
 * application the event loop thread. Other threads post a message instead.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * final class Toast implements View {
 *     record Hide(Toast toast) implements Msg { }
 *
 *     private final String text;
 *     private ViewContext context;
 *
 *     Toast(String text) {
 *         this.text = text;
 *     }
 *
 *     @Override
 *     public Cmd onEnter(ViewContext context) {
 *         this.context = context;
 *         return Cmd.tick(Duration.ofSeconds(2), at -> new Hide(this));
 *     }
 *
 *     @Override
 *     public DispatchResult handle(Msg msg) {
 *         if (msg instanceof Hide(Toast toast) && toast == this) {
 *             context.close();
 *             return DispatchResult.consumed();
 *         }
 *         return DispatchResult.ignored();
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         int column = Math.max(0, context.columns() - text.length() - 1);
 *         screen.putString(column, context.rows() - 1, text, Style.DEFAULT.withReverse(true));
 *     }
 *
 *     @Override
 *     public boolean isModal() {
 *         return false;
 *     }
 *
 *     @Override
 *     public boolean isOpaque() {
 *         return false;
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see View#onEnter(ViewContext)
 * @see ViewStack
 * @since 0.1.0
 */
public final class ViewContext {

    /**
     * The stack this stay belongs to.
     */
    @NotNull
    private final ViewStack stack;

    /**
     * The view of this stay.
     */
    @NotNull
    private final View view;

    /**
     * Whether the stack has started this stay by calling {@link View#onEnter(ViewContext)}.
     *
     * <p>The stack records it so that views placed on the stack before it started receive no
     * suspend, resume or exit callback before they have been entered. Written only by the stack,
     * on its thread.</p>
     */
    private boolean entered;

    /**
     * Whether this stay currently has an outstanding {@link View#onSuspend()} that no
     * {@link View#onResume()} has answered yet.
     *
     * <p>Set right before the stack calls {@link View#onSuspend()} and cleared right before it
     * calls {@link View#onResume()}, so a stay that was never suspended - possible only while
     * {@link ViewStack#init()} replays views placed before the start - is never resumed either.
     * Written only by the stack, on its thread.</p>
     */
    private boolean suspended;

    /**
     * Creates the context of one stay.
     *
     * <p>Package-private: only {@link ViewStack} creates contexts, one per push, and stores them
     * as its entries.</p>
     *
     * @param stack the stack the view is placed on; must not be {@code null}
     * @param view  the view placed on the stack; must not be {@code null}
     */
    ViewContext(@NotNull final ViewStack stack, @NotNull final View view) {
        this.stack = stack;
        this.view = view;
    }

    /**
     * Returns the stack of this stay.
     *
     * <p>A view uses it to push further views, for example a dialog from a key binding.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * context.stack().push(new SettingsView());
     * }</pre>
     *
     * @return the stack; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public ViewStack stack() {
        return this.stack;
    }

    /**
     * Returns the view of this stay.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * boolean mine = context.view() == this;   // true inside the view that received it
     * }</pre>
     *
     * @return the view; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public View view() {
        return this.view;
    }

    /**
     * Returns whether this stay is current: the view is on the stack with this context.
     *
     * <p>{@code false} once the view has been popped, replaced or removed - also when the same
     * view instance has been pushed again, because that is a new stay with a new context.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (context.isOnStack()) {
     *     status = "still open";
     * }
     * }</pre>
     *
     * @return {@code true} if this exact context is one of the stack's entries
     */
    @Contract(pure = true)
    public boolean isOnStack() {
        return this.stack.indexOf(this) >= 0;
    }

    /**
     * Returns whether this stay is the top of the stack.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Style title = context.isTop() ? style.withBold(true) : style.withDim(true);
     * }</pre>
     *
     * @return {@code true} if this exact context is the stack's last entry
     */
    @Contract(pure = true)
    public boolean isTop() {
        return this.stack.isTopEntry(this);
    }

    /**
     * Removes the view of this stay from the stack.
     *
     * <p>If this stay is current, the effect is exactly {@link ViewStack#remove(View)} of the
     * view: {@link View#onExit()} runs and, if the view was on top, the new top view's
     * {@link View#onResume()}. Otherwise nothing happens, so closing twice is harmless.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (key.equals(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.NONE))) {
     *     context.close();
     *     return DispatchResult.consumed();
     * }
     * }</pre>
     *
     * @return {@code true} if the view was removed, {@code false} if this stay was already over
     * @throws IllegalStateException if the stack is rendering
     * @throws NullPointerException  if a lifecycle callback returns {@code null}
     */
    public boolean close() {
        if (!isOnStack()) {
            this.stack.requireNotRendering();
            return false;
        }
        return this.stack.remove(this.view);
    }

    /**
     * Returns the number of columns of the latest screen size the stack received.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * int column = Math.max(0, context.columns() - text.length());
     * }</pre>
     *
     * @return the columns, or {@code 0} before the first resize event
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int columns() {
        return this.stack.columns();
    }

    /**
     * Returns the number of rows of the latest screen size the stack received.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * int bottomRow = Math.max(0, context.rows() - 1);
     * }</pre>
     *
     * @return the rows, or {@code 0} before the first resize event
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int rows() {
        return this.stack.rows();
    }

    /**
     * Returns whether the stack has entered this stay.
     *
     * @return {@code true} once {@link #markEntered()} has been called
     */
    @Contract(pure = true)
    boolean isEntered() {
        return this.entered;
    }

    /**
     * Records that the stack is entering this stay.
     *
     * <p>Called by the stack right before {@link View#onEnter(ViewContext)}, so that a view which
     * changes the stack from its own {@code onEnter} already counts as entered.</p>
     */
    void markEntered() {
        this.entered = true;
    }

    /**
     * Returns whether this stay has an outstanding suspend that has not been resumed.
     *
     * @return {@code true} between {@link #markSuspended()} and {@link #clearSuspended()}
     */
    @Contract(pure = true)
    boolean isSuspended() {
        return this.suspended;
    }

    /**
     * Records that the stack is suspending this stay.
     *
     * <p>Called by the stack right before {@link View#onSuspend()}, mirroring
     * {@link #markEntered()}, so the flag reflects the attempt even if the callback throws.</p>
     */
    void markSuspended() {
        this.suspended = true;
    }

    /**
     * Records that the stack is resuming this stay.
     *
     * <p>Called by the stack right before {@link View#onResume()}; a stay whose flag is already
     * clear receives no {@code onResume} call.</p>
     */
    void clearSuspended() {
        this.suspended = false;
    }
}
