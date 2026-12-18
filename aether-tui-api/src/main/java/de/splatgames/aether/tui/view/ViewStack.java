package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.render.ScreenBuffer;
import org.jetbrains.annotations.CheckReturnValue;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The stack of views an application runs: the bottom view is its main screen, views above it are
 * pages, dialogs and toasts.
 *
 * <p>A view stack is the {@link Program} the event loop runs - there is no second loop. It passes
 * the loop's calls on to its views: it routes each message to the views that should see it,
 * renders the visible views from the bottom up, and collects the commands of every view callback
 * into the command it returns to the loop. The standard prompt of an application is simply the
 * bottom view; nothing about it is special.</p>
 *
 * <h2>Structural Operations</h2>
 * <ul>
 *   <li>{@link #push(View)} - the old top view is suspended, the new view entered;</li>
 *   <li>{@link #pop()} - the top view exits, the view below resumes;</li>
 *   <li>{@link #replace(View)} - the top view exits, the new view enters; the view below is not
 *       resumed;</li>
 *   <li>{@link #remove(View)} - any view exits; if it was on top, the view below resumes;</li>
 *   <li>{@link ViewContext#close()} - a view removes itself.</li>
 * </ul>
 * <p>Views are compared by identity; a view instance is on the stack at most once, and may be
 * pushed again after it left. Callbacks run immediately, in the documented order, and may change
 * the stack themselves. If a callback throws, the exception propagates at once: changes already
 * made to the stack stay made and the remaining steps of that operation are skipped. The commands
 * callbacks return are collected and returned by the next {@link #init()} or {@link #update(Msg)}.
 * Operations made before {@link #init()} only change the list; the views are entered when the
 * event loop starts the stack, because the application context is not available earlier.</p>
 *
 * <h2>Routing</h2>
 * <ul>
 *   <li><b>Key, paste and mouse input</b> goes to the <em>input chain</em>: the top view and the
 *       views below it down to and including the first {@linkplain View#isModal() modal} one.
 *       The views are asked from the top down until one consumes the input; views below the chain
 *       never see it. Mouse events are routed like keys; hit testing is the view's business.</li>
 *   <li><b>Resize events</b> update {@link #columns()} and {@link #rows()} first and then go to
 *       every view, bottom to top, whatever the views answer.</li>
 *   <li><b>Any other message</b> - application messages, results of background work, ticks - is
 *       offered to every view from the top down, regardless of modality, until one consumes it.
 *       A message nobody consumes is dropped.</li>
 * </ul>
 * <p>Delivery works on a snapshot of the stack taken when the message arrives. A view that left
 * the stack during delivery is skipped; a view pushed during delivery does not receive the
 * message that caused the push.</p>
 *
 * <h2>Rendering</h2>
 * <p>{@link #render(ScreenBuffer)} draws from the topmost {@linkplain View#isOpaque() opaque}
 * view (or the bottom view if none is opaque) up to the top view, in stack order, into the same
 * full-screen buffer. After each view that is not in the input chain, the text cursor is hidden,
 * so only a view that receives input can show the cursor. Views must not change the stack while
 * rendering.</p>
 *
 * <h2>Commands, Mouse Mode and Quitting</h2>
 * <p>The command returned by {@link #init()} and {@link #update(Msg)} is the batch of, in this
 * order: every command collected from view callbacks since the last call, in the order they were
 * returned; a {@link Cmd#mouseMode(MouseMode)} when the mouse mode the input chain needs has
 * changed; and {@link Cmd#quit()} when the stack is empty. The mouse mode the chain needs is the
 * most detailed {@link View#mouseMode()} of its views, {@link MouseMode#OFF} for an empty stack.
 * Quit comes last because the event loop skips what follows a quit. Consequently popping the last
 * view ends the application; an application that must never end simply never removes its bottom
 * view.</p>
 *
 * <h2>Failures</h2>
 * <ul>
 *   <li>{@link #update(Msg)} before {@link #init()}, a second {@code init}, and a call of
 *       {@code init}, {@code update} or {@code render} from inside the stack's own callbacks throw
 *       {@link IllegalStateException}.</li>
 *   <li>A structural operation during rendering throws {@link IllegalStateException}.</li>
 *   <li>A view callback that returns {@code null} is reported as a {@link NullPointerException}
 *       whose message names the method, for example {@code "handle returned null"}.</li>
 * </ul>
 * <p>A stack runs one session: {@code init} can be called only once.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. A view stack and its views are confined to one thread at a time - in an
 * application the event loop thread, on which the loop calls {@code init}, {@code update} and
 * {@code render}. Other threads post a message to the event loop instead of changing the stack.
 * No thread check is made; the re-entrancy and rendering guards are enforced.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * final class Prompt implements View {
 *     private final Keymap<Supplier<Cmd>> keymap = new Keymap<>();
 *     private ViewContext context;
 *
 *     @Override
 *     public Cmd onEnter(ViewContext context) {
 *         this.context = context;
 *         keymap.bind(new KeyEvent.CharKey('o', Modifiers.CONTROL), "settings", () -> {
 *             context.stack().push(new SettingsDialog());
 *             return Cmd.none();
 *         });
 *         keymap.bind(new KeyEvent.CharKey('c', Modifiers.CONTROL), "quit", Cmd::quit);
 *         return Cmd.none();
 *     }
 *
 *     @Override
 *     public DispatchResult handle(Msg msg) {
 *         return msg instanceof Msg.Input(KeyEvent key) ? Keymap.dispatch(keymap, key) : DispatchResult.ignored();
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         screen.putString(0, 0, "> ", AetherContext.current().theme().baseStyle());
 *         screen.setCursor(new Position(2, 0));
 *     }
 * }
 *
 * ViewStack stack = new ViewStack();
 * stack.push(new Prompt());
 * try (Terminal terminal = Terminal.open();
 *      EventLoop loop = EventLoop.builder(terminal).build()) {
 *     loop.run(stack);
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see View
 * @see ViewContext
 * @see Program
 * @since 0.1.0
 */
public final class ViewStack implements Program {

    /**
     * The message of the exception thrown when the stack is changed while rendering.
     */
    @NotNull
    private static final String RENDERING = "the view stack must not change while rendering";

    /**
     * The message of the exception thrown when the stack is re-entered while dispatching.
     */
    @NotNull
    private static final String DISPATCHING = "the view stack is already dispatching";

    /**
     * The entries from bottom to top, one context per stay of a view.
     *
     * <p>The contexts themselves are the entries, so a context is current exactly when this list
     * holds that instance; no separate entry type is needed. Confined to the stack's thread.</p>
     */
    @NotNull
    private final List<ViewContext> entries = new ArrayList<>();

    /**
     * The commands collected from view callbacks and handlers, in the order they were returned.
     *
     * <p>Emptied by {@link #finish()}, which returns them from the next {@code init} or
     * {@code update}. Confined to the stack's thread.</p>
     */
    @NotNull
    private final List<Cmd> pending = new ArrayList<>();

    /**
     * Whether {@link #init()} has begun; before that, structural operations run no callbacks.
     */
    private boolean started;

    /**
     * Whether {@link #init()} or {@link #update(Msg)} is running; guards against re-entrant
     * calls.
     */
    private boolean dispatching;

    /**
     * Whether {@link #render(ScreenBuffer)} is running; structural operations throw while it is
     * set.
     */
    private boolean rendering;

    /**
     * The mouse mode last requested from the event loop.
     *
     * <p>Starts as {@link MouseMode#OFF}, the mode a session starts with, so a stack whose views
     * never ask for the mouse never emits a mouse command.</p>
     */
    @NotNull
    private MouseMode requestedMouse = MouseMode.OFF;

    /**
     * The columns of the latest resize event, {@code 0} before the first one.
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    private int columns;

    /**
     * The rows of the latest resize event, {@code 0} before the first one.
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    private int rows;

    /**
     * Creates an empty stack.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ViewStack stack = new ViewStack();
     * stack.push(new MainScreen());
     * loop.run(stack);
     * }</pre>
     */
    public ViewStack() {
    }

    /**
     * Places a view on top of the stack.
     *
     * <p>Once the stack has started, the old top view's {@link View#onSuspend()} runs first, if
     * there is a top view; then the view is placed on the stack with a new {@link ViewContext};
     * then its {@link View#onEnter(ViewContext)} runs. If suspending the old top itself pushes a
     * further view, that further view is suspended in turn before this view is placed, so the
     * view actually left on top when this one is entered has always been suspended. Before
     * {@link #init()} the view is only placed on the stack.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * keymap.bind(new KeyEvent.CharKey('o', Modifiers.CONTROL), "settings", () -> {
     *     stack.push(new SettingsDialog());
     *     return Cmd.none();
     * });
     * }</pre>
     *
     * @param view the view to push; must not be {@code null}
     * @throws NullPointerException     if {@code view} is {@code null}, or a callback returns
     *                                  {@code null}
     * @throws IllegalArgumentException if {@code view} is already on the stack. If it is not on
     *                                  the stack yet when this call begins, but suspending the
     *                                  old top places it there itself, the suspend and that
     *                                  placement stay in effect - the placed view is left on
     *                                  top, suspended, with no {@code onResume} to answer it -
     *                                  and only the placement this call was asked to make does
     *                                  not happen
     * @throws IllegalStateException    if the stack is rendering
     */
    public void push(@NotNull final View view) {
        Objects.requireNonNull(view, "view");
        requireNotRendering();
        requireAbsent(view);
        suspendCurrentTop();
        appendAndEnter(view);
    }

    /**
     * Removes the top view.
     *
     * <p>Once the stack has started, the view is removed, then its {@link View#onExit()} runs,
     * then the new top view's {@link View#onResume()} runs, if there is one, it is still the top
     * view, and it had previously been suspended - true of every view this call itself uncovers.
     * Before {@link #init()} the view is only removed. Popping the last view makes the next
     * command returned to the event loop end with {@link Cmd#quit()}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (key.equals(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.NONE))) {
     *     stack.pop();
     *     return DispatchResult.consumed();
     * }
     * }</pre>
     *
     * @return the removed view; never {@code null}
     * @throws IllegalStateException if the stack is empty (message {@code "the view stack is
     *                               empty"}) or rendering
     * @throws NullPointerException  if a callback returns {@code null}
     */
    @NotNull
    public View pop() {
        requireNotRendering();
        if (this.entries.isEmpty()) {
            throw new IllegalStateException("the view stack is empty");
        }
        final ViewContext removed = this.entries.removeLast();
        leave(removed, true);
        return removed.view();
    }

    /**
     * Replaces the top view with another view.
     *
     * <p>On an empty stack this is exactly {@link #push(View)}. Otherwise, once the stack has
     * started, the top view is removed, its {@link View#onExit()} runs, the new view is placed on
     * the stack and its {@link View#onEnter(ViewContext)} runs. The view that was directly below
     * the removed one is neither resumed nor suspended. If {@code onExit} itself pushes a further
     * view, that view - not the original one below - ends up directly below the new view, and is
     * suspended first, exactly as an extra {@link #push(View)} would suspend it. Before
     * {@link #init()} the views are only exchanged.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // a wizard moving to its next page
     * context.stack().replace(new WizardPage(2));
     * }</pre>
     *
     * @param view the view to place on top; must not be {@code null}
     * @throws NullPointerException     if {@code view} is {@code null}, or a callback returns
     *                                  {@code null}
     * @throws IllegalArgumentException if {@code view} is already on the stack, including when it
     *                                  is the top view itself. If it is not on the stack yet when
     *                                  this call begins, but the removed top's {@code onExit}
     *                                  places it there itself, the exit and that placement stay in
     *                                  effect - the placed view is left on top, suspended, with no
     *                                  {@code onResume} to answer it - and only the placement this
     *                                  call was asked to make does not happen
     * @throws IllegalStateException    if the stack is rendering
     */
    public void replace(@NotNull final View view) {
        Objects.requireNonNull(view, "view");
        requireNotRendering();
        requireAbsent(view);
        if (this.entries.isEmpty()) {
            push(view);
            return;
        }
        final ViewContext removed = this.entries.removeLast();
        final ViewContext below = this.entries.isEmpty() ? null : this.entries.getLast();
        if (this.started) {
            exit(removed);
        }
        suspendAboveUnchanged(below);
        appendAndEnter(view);
    }

    /**
     * Removes a view wherever it is on the stack.
     *
     * <p>If the view is not on the stack, nothing happens. Otherwise, once the stack has started,
     * the view is removed, its {@link View#onExit()} runs, and - if it was the top view - the new
     * top view's {@link View#onResume()} runs, if there is one, it is still the top view, and it
     * had previously been suspended - true of every view this call itself uncovers. Before
     * {@link #init()} the view is only removed.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (msg instanceof DownloadFinished && stack.contains(progressToast)) {
     *     stack.remove(progressToast);
     * }
     * }</pre>
     *
     * @param view the view to remove; must not be {@code null}
     * @return {@code true} if the view was removed, {@code false} if it was not on the stack
     * @throws NullPointerException  if {@code view} is {@code null}, or a callback returns
     *                               {@code null}
     * @throws IllegalStateException if the stack is rendering
     */
    public boolean remove(@NotNull final View view) {
        Objects.requireNonNull(view, "view");
        requireNotRendering();
        final int index = indexOfView(view);
        if (index < 0) {
            return false;
        }
        final boolean wasTop = index == this.entries.size() - 1;
        final ViewContext removed = this.entries.remove(index);
        leave(removed, wasTop);
        return true;
    }

    /**
     * Returns the top view.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * boolean dialogOpen = stack.top().orElse(null) instanceof SettingsDialog;
     * }</pre>
     *
     * @return the top view, or an empty optional if the stack is empty; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<View> top() {
        return this.entries.isEmpty() ? Optional.empty() : Optional.of(this.entries.getLast().view());
    }

    /**
     * Returns the views from bottom to top.
     *
     * <p>The list is a snapshot: later changes to the stack do not affect it.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * String path = stack.views().stream()
     *         .map(view -> view.getClass().getSimpleName())
     *         .collect(Collectors.joining(" > "));
     * }</pre>
     *
     * @return an unmodifiable snapshot of the views; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<View> views() {
        final List<View> views = new ArrayList<>(this.entries.size());
        for (final ViewContext entry : this.entries) {
            views.add(entry.view());
        }
        return List.copyOf(views);
    }

    /**
     * Returns whether a view is on the stack, compared by identity.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (!stack.contains(helpView)) {
     *     stack.push(helpView);
     * }
     * }</pre>
     *
     * @param view the view; must not be {@code null}
     * @return {@code true} if this exact instance is on the stack
     * @throws NullPointerException if {@code view} is {@code null}
     */
    @Contract(pure = true)
    public boolean contains(@NotNull final View view) {
        Objects.requireNonNull(view, "view");
        return indexOfView(view) >= 0;
    }

    /**
     * Returns the number of views on the stack.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * boolean nested = stack.size() > 1;
     * }</pre>
     *
     * @return the number of views
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int size() {
        return this.entries.size();
    }

    /**
     * Returns whether the stack has no view.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new ViewStack().isEmpty();   // true
     * }</pre>
     *
     * @return {@code true} if no view is on the stack
     */
    @Contract(pure = true)
    public boolean isEmpty() {
        return this.entries.isEmpty();
    }

    /**
     * Returns the number of columns of the latest resize event passed to {@link #update(Msg)}.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Region screen = new Region(0, 0, stack.columns(), stack.rows());
     * }</pre>
     *
     * @return the columns, or {@code 0} before the first resize event
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int columns() {
        return this.columns;
    }

    /**
     * Returns the number of rows of the latest resize event passed to {@link #update(Msg)}.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * int lastRow = Math.max(0, stack.rows() - 1);
     * }</pre>
     *
     * @return the rows, or {@code 0} before the first resize event
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int rows() {
        return this.rows;
    }

    /**
     * Starts the stack: enters the views placed on it before the event loop started.
     *
     * <p>The views are entered bottom to top: each view still on the stack is entered and, if it is
     * not the top view afterwards, suspended at once. For {@code [A, B]} that is
     * {@code A.onEnter}, {@code A.onSuspend}, {@code B.onEnter}. Structural changes made by these
     * callbacks take effect immediately; a view pushed by one of them before the others have had
     * their turn is placed and entered exactly as {@link #push(View)} would, on top of the whole
     * stack, and every replayed view that ends up below it is suspended right after it entered. No
     * covered view is ever left running as if it were the top.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ViewStack stack = new ViewStack();
     * stack.push(new MainScreen());
     * Cmd first = stack.init();   // MainScreen.onEnter has run
     * }</pre>
     *
     * @return the batch of the collected commands, the mouse mode change if any, and
     *         {@link Cmd#quit()} if the stack is empty afterwards; never {@code null}
     * @throws IllegalStateException if {@code init} was already called, or the stack is
     *                               dispatching or rendering
     * @throws NullPointerException  if a view callback returns {@code null}
     */
    @Override
    @CheckReturnValue
    @NotNull
    public Cmd init() {
        requireNotRendering();
        if (this.dispatching) {
            throw new IllegalStateException(DISPATCHING);
        }
        if (this.started) {
            throw new IllegalStateException("init was already called");
        }
        this.started = true;
        this.dispatching = true;
        try {
            for (final ViewContext entry : List.copyOf(this.entries)) {
                if (entry.isEntered() || indexOf(entry) < 0) {
                    continue;
                }
                enter(entry);
                // A replayed view that is not the top - covered by a later replayed view or by one a
                // callback already pushed - is suspended right after it entered, so no covered view
                // ever runs as if it were the top.
                if (indexOf(entry) >= 0 && !isTopEntry(entry)) {
                    suspend(entry);
                }
            }
            return finish();
        } finally {
            this.dispatching = false;
        }
    }

    /**
     * Routes one message to the views that should see it.
     *
     * <p>See the class documentation for the routing rules. A {@code Msg.Input} of a
     * {@link ResizeEvent} updates {@link #columns()} and {@link #rows()} before any view is
     * called.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ViewStack stack = new ViewStack();
     * stack.push(new MainScreen());
     * Cmd started = stack.init();
     * Cmd cmd = stack.update(new Msg.Input(new ResizeEvent(80, 24)));
     * }</pre>
     *
     * @param msg the message; must not be {@code null}
     * @return the batch of the collected commands, the mouse mode change if any, and
     *         {@link Cmd#quit()} if the stack is empty afterwards; never {@code null}
     * @throws NullPointerException  if {@code msg} is {@code null} or a view callback returns
     *                               {@code null}
     * @throws IllegalStateException if {@link #init()} has not been called, or the stack is
     *                               dispatching or rendering
     */
    @Override
    @CheckReturnValue
    @NotNull
    public Cmd update(@NotNull final Msg msg) {
        Objects.requireNonNull(msg, "msg");
        if (!this.started) {
            throw new IllegalStateException("init has not been called");
        }
        requireNotRendering();
        if (this.dispatching) {
            throw new IllegalStateException(DISPATCHING);
        }
        this.dispatching = true;
        try {
            if (msg instanceof Msg.Input(InputEvent event)) {
                switch (event) {
                    case ResizeEvent resize -> {
                        this.columns = resize.columns();
                        this.rows = resize.rows();
                        deliverToAll(msg);
                    }
                    case KeyEvent key -> deliverUntilConsumed(inputChain(), msg);
                    case PasteEvent paste -> deliverUntilConsumed(inputChain(), msg);
                    case MouseEvent mouse -> deliverUntilConsumed(inputChain(), msg);
                }
            } else {
                deliverUntilConsumed(this.entries.reversed(), msg);
            }
            return finish();
        } finally {
            this.dispatching = false;
        }
    }

    /**
     * Renders the visible views into the screen buffer.
     *
     * <p>Views are rendered from the topmost opaque view - or the bottom view if none is opaque -
     * up to the top view. After each view outside the input chain the cursor is hidden. The
     * buffer is not cleared first; the event loop passes a cleared buffer. An empty stack draws
     * nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer screen = new ScreenBuffer(80, 24);
     * stack.render(screen);
     * Frame frame = screen.toFrame();
     * }</pre>
     *
     * @param screen the cleared buffer to draw into; must not be {@code null}
     * @throws NullPointerException  if {@code screen} is {@code null}
     * @throws IllegalStateException if the stack is dispatching or already rendering, or a view
     *                               changes the stack while rendering
     */
    @Override
    public void render(@NotNull final ScreenBuffer screen) {
        Objects.requireNonNull(screen, "screen");
        if (this.dispatching) {
            throw new IllegalStateException(DISPATCHING);
        }
        if (this.rendering) {
            throw new IllegalStateException("the view stack is already rendering");
        }
        this.rendering = true;
        try {
            final int chainStart = this.entries.size() - inputChain().size();
            int start = 0;
            for (int index = this.entries.size() - 1; index >= 0; index--) {
                if (this.entries.get(index).view().isOpaque()) {
                    start = index;
                    break;
                }
            }
            for (int index = start; index < this.entries.size(); index++) {
                this.entries.get(index).view().render(screen);
                if (index < chainStart) {
                    screen.hideCursor();
                }
            }
        } finally {
            this.rendering = false;
        }
    }

    /**
     * Returns the index of an entry, compared by identity.
     *
     * <p>Package-private for {@link ViewContext#isOnStack()}; identity is what makes a context of
     * an earlier stay stale.</p>
     *
     * @param entry the context to look for; must not be {@code null}
     * @return the index of this exact context, or {@code -1} if it is not an entry
     */
    @Contract(pure = true)
    int indexOf(@NotNull final ViewContext entry) {
        for (int index = 0; index < this.entries.size(); index++) {
            if (this.entries.get(index) == entry) {
                return index;
            }
        }
        return -1;
    }

    /**
     * Returns whether an entry is the top entry.
     *
     * <p>Package-private for {@link ViewContext#isTop()}.</p>
     *
     * @param entry the context; must not be {@code null}
     * @return {@code true} if this exact context is the last entry
     */
    @Contract(pure = true)
    boolean isTopEntry(@NotNull final ViewContext entry) {
        return !this.entries.isEmpty() && this.entries.getLast() == entry;
    }

    /**
     * Rejects an operation while the stack is rendering.
     *
     * <p>Package-private so that {@link ViewContext#close()} rejects closing during rendering
     * even when its stay is already over.</p>
     *
     * @throws IllegalStateException if the stack is rendering
     */
    void requireNotRendering() {
        if (this.rendering) {
            throw new IllegalStateException(RENDERING);
        }
    }

    /**
     * Rejects a view that is already on the stack.
     *
     * @param view the view to check; must not be {@code null}
     * @throws IllegalArgumentException if {@code view} is on the stack
     */
    private void requireAbsent(@NotNull final View view) {
        if (indexOfView(view) >= 0) {
            throw new IllegalArgumentException("view is already on the stack");
        }
    }

    /**
     * Appends a new entry for a view and, once started, enters it.
     *
     * <p>The duplicate check is repeated because a callback that ran earlier in the same
     * operation - the old top's {@code onSuspend} or {@code onExit} - may have pushed this very
     * view, and a view must never be on the stack twice.</p>
     *
     * @param view the view to place on top; must not be {@code null}
     * @throws IllegalArgumentException if {@code view} is already on the stack
     * @throws NullPointerException     if {@code onEnter} returns {@code null}
     */
    private void appendAndEnter(@NotNull final View view) {
        requireAbsent(view);
        final ViewContext entry = new ViewContext(this, view);
        this.entries.add(entry);
        if (this.started) {
            enter(entry);
        }
    }

    /**
     * Suspends the current top entry before a new view is placed above it, following any nested
     * operation that changes what the top is - or whether it is still suspended - while it is
     * being suspended.
     *
     * <p>Used by {@link #push(View)}. A view suspended by its own nested structural operation
     * does not get a second, reentrant call here; see {@link #suspend(ViewContext)}. If that
     * nested operation left a different entry on top, that entry is suspended in turn, and so on
     * until the top is stable. If instead the nested operation resumed the very entry this method
     * just suspended - for example by removing a further entry that entry had itself covered -
     * that entry is suspended once more, so the view this method leaves on top always has an
     * outstanding suspend of its own when it returns, unless that view has not been entered yet -
     * possible only while {@link #init()} replays the views placed before the start - in which
     * case {@link #suspend(ViewContext)} itself does nothing and the top is already stable.</p>
     */
    private void suspendCurrentTop() {
        if (!this.started) {
            return;
        }
        ViewContext top = this.entries.isEmpty() ? null : this.entries.getLast();
        while (top != null) {
            suspend(top);
            final ViewContext current = this.entries.isEmpty() ? null : this.entries.getLast();
            if (current == top && (current.isSuspended() || !current.isEntered())) {
                return;
            }
            top = current;
        }
    }

    /**
     * Suspends whatever a nested operation placed above {@code original} while the removed top's
     * {@link View#onExit()} ran, leaving {@code original} itself untouched - unless that nested
     * operation resumed {@code original} in the process, in which case it is suspended again.
     *
     * <p>Used by {@link #replace(View)}, for which the entry directly below the removed top is,
     * in the ordinary case, neither resumed nor suspended. If {@code onExit} pushed a further
     * view, that view - not {@code original} - is now directly below the replacement and must be
     * suspended before it is covered, exactly as {@link #suspendCurrentTop()} would. If instead
     * {@code onExit} uncovered {@code original} itself - by removing a view that had covered it -
     * and left it as the top, {@code original} no longer has an outstanding suspend, so it is
     * suspended once more before the replacement covers it: the view left directly below the
     * replacement always has an outstanding suspend of its own, unless that view has not been
     * entered yet - possible only while {@link #init()} replays the views placed before the
     * start - in which case {@link #suspend(ViewContext)} itself does nothing and the top is
     * already stable.</p>
     *
     * @param original the entry that was directly below the removed top before {@code onExit}
     *                 ran, or {@code null} if the stack was left empty
     */
    private void suspendAboveUnchanged(@Nullable final ViewContext original) {
        if (!this.started) {
            return;
        }
        ViewContext top = this.entries.isEmpty() ? null : this.entries.getLast();
        while (top != null && (top != original || !top.isSuspended())) {
            suspend(top);
            final ViewContext current = this.entries.isEmpty() ? null : this.entries.getLast();
            if (current == top && (current.isSuspended() || !current.isEntered())) {
                return;
            }
            top = current;
        }
    }

    /**
     * Finishes the removal of an entry that has already been taken off the list.
     *
     * <p>Shared by {@link #pop()} and {@link #remove(View)}. The new top is determined before
     * {@code onExit} runs and resumed only if it is still the top afterwards and still has an
     * outstanding suspend: if {@code onExit} changed the stack, the nested operation has already
     * sent the callbacks that fit the new situation. A view that was never entered - possible only
     * while {@link #init()} replays the views placed before the start - receives no
     * {@code onExit} call, since {@link #exit(ViewContext)} itself does nothing for it, but the
     * entry it uncovers can still need resuming: {@link #init()} suspends that entry in
     * anticipation of entering this one, and a nested operation may remove this one again before
     * it is entered, in which case the entry below it must be resumed exactly as if a fully
     * entered view had been removed.</p>
     *
     * @param removed the removed entry; must not be {@code null}
     * @param wasTop  whether the removed entry was the top entry
     * @throws NullPointerException if a callback returns {@code null}
     */
    private void leave(@NotNull final ViewContext removed, final boolean wasTop) {
        if (!this.started) {
            return;
        }
        final ViewContext newTop = wasTop && !this.entries.isEmpty() ? this.entries.getLast() : null;
        exit(removed);
        if (newTop != null && isTopEntry(newTop)) {
            resume(newTop);
        }
    }

    /**
     * Marks an entry as entered and runs its view's {@link View#onEnter(ViewContext)}.
     *
     * @param entry the entry to enter; must not be {@code null}
     * @throws NullPointerException if the callback returns {@code null}
     */
    private void enter(@NotNull final ViewContext entry) {
        entry.markEntered();
        collect(entry.view().onEnter(entry), "onEnter returned null");
    }

    /**
     * Runs an entered view's {@link View#onSuspend()}.
     *
     * <p>A view that has not been entered yet - possible only while {@link #init()} replays the
     * views placed before the start - receives no callback. A view that already has an outstanding
     * suspend receives no second one: {@code onSuspend} and {@code onResume} strictly alternate
     * for every stay, including when a nested structural operation triggered from inside a
     * callback reaches the same entry again. Marks the entry as having an outstanding suspend
     * before the callback runs, so {@link #resume(ViewContext)} answers it even if the callback
     * throws.</p>
     *
     * @param entry the entry to suspend; must not be {@code null}
     * @throws NullPointerException if the callback returns {@code null}
     */
    private void suspend(@NotNull final ViewContext entry) {
        if (entry.isEntered() && !entry.isSuspended()) {
            entry.markSuspended();
            collect(entry.view().onSuspend(), "onSuspend returned null");
        }
    }

    /**
     * Runs an entered view's {@link View#onResume()}.
     *
     * <p>An entry with no outstanding suspend - possible only for a view entered while a nested
     * structural operation had already placed another, later-suspended view above it - receives
     * no callback, since it was never told it had lost the top.</p>
     *
     * @param entry the entry to resume; must not be {@code null}
     * @throws NullPointerException if the callback returns {@code null}
     */
    private void resume(@NotNull final ViewContext entry) {
        if (entry.isEntered() && entry.isSuspended()) {
            entry.clearSuspended();
            collect(entry.view().onResume(), "onResume returned null");
        }
    }

    /**
     * Runs an entered view's {@link View#onExit()}.
     *
     * @param entry the removed entry; must not be {@code null}
     * @throws NullPointerException if the callback returns {@code null}
     */
    private void exit(@NotNull final ViewContext entry) {
        if (entry.isEntered()) {
            collect(entry.view().onExit(), "onExit returned null");
        }
    }

    /**
     * Appends a callback's command to the pending commands.
     *
     * @param command the command a callback returned; may be {@code null}, which is rejected
     * @param message the message of the exception for a {@code null} command; must not be
     *                {@code null}
     * @throws NullPointerException if {@code command} is {@code null}
     */
    private void collect(@Nullable final Cmd command, @NotNull final String message) {
        this.pending.add(Objects.requireNonNull(command, message));
    }

    /**
     * Delivers a message to every view, bottom to top, regardless of the results.
     *
     * @param msg the message; must not be {@code null}
     * @throws NullPointerException if a view's {@code handle} returns {@code null}
     */
    private void deliverToAll(@NotNull final Msg msg) {
        for (final ViewContext entry : List.copyOf(this.entries)) {
            if (indexOf(entry) >= 0) {
                deliver(entry, msg);
            }
        }
    }

    /**
     * Delivers a message to views in the given order until one consumes it.
     *
     * <p>The order is copied first, so views pushed during delivery are not reached; views that
     * left the stack during delivery are skipped.</p>
     *
     * @param order the entries to ask, in order; must not be {@code null}
     * @param msg   the message; must not be {@code null}
     * @throws NullPointerException if a view's {@code handle} returns {@code null}
     */
    private void deliverUntilConsumed(@NotNull final List<ViewContext> order, @NotNull final Msg msg) {
        for (final ViewContext entry : List.copyOf(order)) {
            if (indexOf(entry) >= 0 && deliver(entry, msg)) {
                return;
            }
        }
    }

    /**
     * Hands a message to one view and collects the command of a consumed result.
     *
     * @param entry the entry whose view handles the message; must not be {@code null}
     * @param msg   the message; must not be {@code null}
     * @return {@code true} if the view consumed the message
     * @throws NullPointerException if the view's {@code handle} returns {@code null}
     */
    private boolean deliver(@NotNull final ViewContext entry, @NotNull final Msg msg) {
        final DispatchResult result = Objects.requireNonNull(entry.view().handle(msg), "handle returned null");
        return switch (result) {
            case DispatchResult.Consumed(Cmd command) -> {
                this.pending.add(command);
                yield true;
            }
            case DispatchResult.Ignored ignored -> false;
        };
    }

    /**
     * Returns the current input chain: the top entry and the entries below it down to and
     * including the first modal one.
     *
     * @return the chain from top to bottom, empty for an empty stack; never {@code null}
     */
    @NotNull
    private List<ViewContext> inputChain() {
        final List<ViewContext> chain = new ArrayList<>();
        for (int index = this.entries.size() - 1; index >= 0; index--) {
            final ViewContext entry = this.entries.get(index);
            chain.add(entry);
            if (entry.view().isModal()) {
                break;
            }
        }
        return chain;
    }

    /**
     * Builds the command returned to the event loop and empties the pending commands.
     *
     * <p>The mouse mode the input chain needs is determined first, so a view that answers
     * {@code null} fails the call before the pending commands are taken. Quit is appended last
     * because the event loop skips the commands of a batch that follow a quit.</p>
     *
     * @return the batch of the pending commands, a mouse mode change if the needed mode differs
     *         from the one last requested, and {@link Cmd#quit()} if the stack is empty; never
     *         {@code null}
     * @throws NullPointerException if a view's {@code mouseMode} returns {@code null}
     */
    @NotNull
    private Cmd finish() {
        MouseMode effective = MouseMode.OFF;
        for (final ViewContext entry : inputChain()) {
            final MouseMode mode = Objects.requireNonNull(entry.view().mouseMode(), "mouseMode returned null");
            if (mode.compareTo(effective) > 0) {
                effective = mode;
            }
        }
        final List<Cmd> result = new ArrayList<>(this.pending);
        this.pending.clear();
        if (effective != this.requestedMouse) {
            result.add(Cmd.mouseMode(effective));
            this.requestedMouse = effective;
        }
        if (this.entries.isEmpty()) {
            result.add(Cmd.quit());
        }
        return Cmd.batch(result);
    }

    /**
     * Returns the index of a view's entry, compared by identity.
     *
     * @param view the view to look for; must not be {@code null}
     * @return the index of the entry holding this exact view, or {@code -1} if it is not on the
     *         stack
     */
    @SuppressWarnings("ReferenceEquality")
    private int indexOfView(@NotNull final View view) {
        for (int index = 0; index < this.entries.size(); index++) {
            if (this.entries.get(index).view() == view) {
                return index;
            }
        }
        return -1;
    }
}
