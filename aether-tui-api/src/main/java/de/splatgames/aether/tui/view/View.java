package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.render.ScreenBuffer;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

/**
 * A screen or overlay of an application: the prompt, a settings page, a dialog, a toast.
 *
 * <p>Views live on a {@link ViewStack}, which the event loop runs. The stack tells a view when it
 * enters and leaves the stack and when it is covered and uncovered, hands it the messages it
 * should see, and asks it to draw itself. A view does not have to follow any particular
 * architecture: it may keep mutable state and change it in {@link #handle(Msg)}, as long as it
 * does so only in the callbacks below. Side effects are never performed directly; every callback
 * returns the {@link Cmd} that the event loop executes.</p>
 *
 * <h2>Lifecycle</h2>
 * <ul>
 *   <li>{@link #onEnter(ViewContext)} - placed on the stack; receives its context;</li>
 *   <li>{@link #onSuspend()} - it was the top view and another view now lies above it;</li>
 *   <li>{@link #onResume()} - it became the top view again;</li>
 *   <li>{@link #onExit()} - removed from the stack.</li>
 * </ul>
 * <p>For every stay on the stack the callbacks follow one order: {@code onEnter}, then any number
 * of {@code onSuspend}/{@code onResume} pairs, then {@code onExit}. {@code onSuspend} and
 * {@code onResume} strictly alternate - a view never receives two {@code onSuspend} calls without
 * an {@code onResume} between them, nor an {@code onResume} without a preceding
 * {@code onSuspend} - even when a callback changes the stack. A view may be exited while it is
 * still suspended.</p>
 * <p>A covered view keeps its state - including its {@link FocusRing} - and keeps receiving
 * resize events and non-input messages. Every callback returns a non-null command; the stack
 * reports {@code null} as a {@link NullPointerException} naming the method, for example
 * {@code "onEnter returned null"}.</p>
 *
 * <h2>Declared Properties</h2>
 * <ul>
 *   <li>{@link #isModal()} - whether input stops at this view ({@code true} by default);</li>
 *   <li>{@link #isOpaque()} - whether this view hides the views below it ({@code true} by
 *       default);</li>
 *   <li>{@link #mouseMode()} - the mouse reporting this view needs while it receives input
 *       ({@link MouseMode#OFF} by default).</li>
 * </ul>
 * <p>The stack reads these whenever it needs them and does not cache them, so a view may change
 * its answers over time. They must not throw.</p>
 *
 * <h2>Input Handling Pattern</h2>
 * <p>A view usually checks its {@link Keymap} first, so shortcuts work whatever has focus, then
 * hands the input to its {@link FocusRing}:</p>
 * <pre>{@code
 * @Override
 * public DispatchResult handle(Msg msg) {
 *     if (msg instanceof Msg.Input(KeyEvent key)) {
 *         DispatchResult shortcut = Keymap.dispatch(keymap, key);
 *         if (shortcut.isConsumed()) {
 *             return shortcut;
 *         }
 *     }
 *     if (msg instanceof Msg.Input(InputEvent event)) {
 *         return focus.dispatch(event);
 *     }
 *     return DispatchResult.ignored();
 * }
 * }</pre>
 *
 * <h2>Thread Safety</h2>
 * <p>All methods are called only by {@link ViewStack}, only on the thread running it - in an
 * application the event loop thread - and never concurrently. Other threads communicate with a
 * view by posting a message to the event loop.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * final class ConfirmQuit implements View {
 *     private ViewContext context;
 *
 *     @Override
 *     public Cmd onEnter(ViewContext context) {
 *         this.context = context;
 *         return Cmd.none();
 *     }
 *
 *     @Override
 *     public DispatchResult handle(Msg msg) {
 *         if (msg instanceof Msg.Input(KeyEvent.CharKey(int codePoint, Modifiers modifiers))) {
 *             if (codePoint == 'y') {
 *                 return DispatchResult.consumed(Cmd.quit());
 *             }
 *             context.close();                        // any other key: back to the view below
 *             return DispatchResult.consumed();
 *         }
 *         return DispatchResult.ignored();
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         ScreenBuffer box = new ScreenBuffer(24, 1);
 *         box.putString(1, 0, "Quit? y = yes, n = no", Style.DEFAULT.withReverse(true));
 *         Layout.drawCentered(screen, box.toFrame());
 *     }
 *
 *     @Override
 *     public boolean isOpaque() {
 *         return false;                               // the view below stays visible
 *     }
 * }
 *
 * // from a key binding of the view below:
 * stack.push(new ConfirmQuit());
 * }</pre>
 *
 * @author Erik Pförtner
 * @see ViewStack
 * @see ViewContext
 * @see DispatchResult
 * @since 0.1.0
 */
public interface View {

    /**
     * Called when this view has just been placed on the stack.
     *
     * <p>The view is on the stack during the call, and {@code context.isOnStack()} is
     * {@code true}. The context stays valid for exactly this stay on the stack; keeping it in a
     * field is the intended use. A view that is pushed again later receives a new context. The
     * callback may change the stack, for example push another view. The default does nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onEnter(ViewContext context) {
     *     this.context = context;
     *     return Cmd.run(() -> loadSettings(), Loaded::new, LoadFailed::new);
     * }
     * }</pre>
     *
     * @param context the handle of this stay on the stack; never {@code null}
     * @return the command entering causes; must not be {@code null}
     */
    @NotNull
    default Cmd onEnter(@NotNull final ViewContext context) {
        return Cmd.none();
    }

    /**
     * Called when this view has just been removed from the stack.
     *
     * <p>The view is no longer on the stack during the call. This is the place to stop work the
     * view started, for example by interrupting a thread it remembered. The default does
     * nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onExit() {
     *     return Cmd.run(() -> saveDraft(), Saved::new, SaveFailed::new);
     * }
     * }</pre>
     *
     * @return the command leaving causes; must not be {@code null}
     */
    @NotNull
    default Cmd onExit() {
        return Cmd.none();
    }

    /**
     * Called when this view was the top view and another view now lies above it.
     *
     * <p>The view stays on the stack and keeps its state. Depending on the view above, it may
     * stop receiving input. The default does nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onSuspend() {
     *     return hover.clear();   // no mouse events arrive while covered by a modal view
     * }
     * }</pre>
     *
     * @return the command suspending causes; must not be {@code null}
     */
    @NotNull
    default Cmd onSuspend() {
        return Cmd.none();
    }

    /**
     * Called when this view has become the top view again.
     *
     * <p>The default does nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onResume() {
     *     return Cmd.run(() -> loadSettings(), Loaded::new, LoadFailed::new);   // refresh
     * }
     * }</pre>
     *
     * @return the command resuming causes; must not be {@code null}
     */
    @NotNull
    default Cmd onResume() {
        return Cmd.none();
    }

    /**
     * Handles one message.
     *
     * <p>Which messages arrive is decided by {@link ViewStack}: input goes to the top view and,
     * past non-modal views, to the views below; resize events go to every view; other messages
     * are offered to every view from the top down until one consumes them. Returning
     * {@link DispatchResult#ignored()} passes the message on. The handler may change the
     * stack.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public DispatchResult handle(Msg msg) {
     *     if (msg instanceof Loaded(Settings settings)) {
     *         this.settings = settings;
     *         return DispatchResult.consumed();
     *     }
     *     return DispatchResult.ignored();
     * }
     * }</pre>
     *
     * @param msg the message; never {@code null}
     * @return whether the message was handled and the command it caused; must not be
     *         {@code null}
     */
    @NotNull
    DispatchResult handle(@NotNull final Msg msg);

    /**
     * Draws this view.
     *
     * <p>{@code screen} is the full-screen buffer, of the terminal's size (possibly
     * {@code 0 x 0}). An opaque view draws the whole screen; a non-opaque view draws only its own
     * part, over the views below it. The method must not change the stack - the stack throws
     * {@link IllegalStateException} - and must not keep the buffer reference, which is valid only
     * during the call.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public void render(ScreenBuffer screen) {
     *     Style style = AetherContext.current().theme().baseStyle();
     *     screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", style));
     *     screen.putString(1, 0, "Settings", style.withBold(true));
     * }
     * }</pre>
     *
     * @param screen the buffer to draw into; never {@code null}
     */
    void render(@NotNull final ScreenBuffer screen);

    /**
     * Returns whether input stops at this view.
     *
     * <p>{@code true}: key, paste and mouse input never reaches the views below, whether this
     * view handles it or not. {@code false}: input this view ignores continues to the view below.
     * Messages other than input are not affected. The default is {@code true}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public boolean isModal() {
     *     return false;   // a toast: keys go on to the prompt below
     * }
     * }</pre>
     *
     * @return {@code true} if views below this one receive no input
     */
    @Contract(pure = true)
    default boolean isModal() {
        return true;
    }

    /**
     * Returns whether this view hides the views below it.
     *
     * <p>{@code true}: the views below are not rendered at all; this view owns the whole screen.
     * {@code false}: the views below are rendered first and this view draws over them, as a
     * dialog or toast does. The default is {@code true}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public boolean isOpaque() {
     *     return false;   // a centered dialog over the current screen
     * }
     * }</pre>
     *
     * @return {@code true} if the views below are not rendered
     */
    @Contract(pure = true)
    default boolean isOpaque() {
        return true;
    }

    /**
     * Returns the mouse reporting this view needs while it receives input.
     *
     * <p>The stack switches the terminal to the most detailed mode requested by the views that
     * currently receive input, and back when they change, so a view never switches the mode
     * itself. Returning {@link Cmd#mouseMode(MouseMode)} from a callback bypasses this
     * bookkeeping and is overridden the next time the requested mode changes. The default is
     * {@link MouseMode#OFF}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public MouseMode mouseMode() {
     *     return MouseMode.ALL_MOTION;   // buttons highlight on hover
     * }
     * }</pre>
     *
     * @return the mouse mode this view needs; must not be {@code null}
     */
    @Contract(pure = true)
    @NotNull
    default MouseMode mouseMode() {
        return MouseMode.OFF;
    }
}
