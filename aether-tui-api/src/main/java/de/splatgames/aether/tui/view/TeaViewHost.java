package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.render.ScreenBuffer;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NonBlocking;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * The {@link View} that runs a {@link TeaView} on a {@link ViewStack}: it holds the current model
 * and drives the route-update cycle.
 *
 * <p>A {@link TeaView} describes a view as pure functions of an immutable model and cannot hold
 * that model itself. The host is the object that is pushed onto the stack. It keeps the model of
 * the current stay, translates the {@link View} callbacks into the methods of the
 * {@code TeaView}, stores every model those methods return, closes the view when a
 * {@link TeaView.Next} asks for it, and returns their commands to the stack.</p>
 *
 * <h2>Lifecycle</h2>
 * <ul>
 *   <li>{@link #onEnter(ViewContext)} - clears the previous model and calls
 *       {@link TeaView#init(ViewContext)}; every stay starts with a fresh model;</li>
 *   <li>{@link #onSuspend()}, {@link #onResume()} - call {@link TeaView#onSuspend(Object)} and
 *       {@link TeaView#onResume(Object)} and apply the result like an update;</li>
 *   <li>{@link #onExit()} - calls {@link TeaView#onExit(Object)} with the final model, which
 *       {@link #model()} keeps returning afterwards, so a view below can read the outcome of a
 *       closed dialog.</li>
 * </ul>
 * <p>{@code init} may change the stack. The stack's callbacks that arrive while it runs are
 * deferred until the initial model exists: a net suspension is reported to
 * {@link TeaView#onSuspend(Object)} afterwards (a suspension that was already answered by a resume
 * is not reported at all), and an exit is reported to {@link TeaView#onExit(Object)} afterwards,
 * after which the host neither suspends nor closes.</p>
 *
 * <h2>Message Handling</h2>
 * <p>{@link #handle(Msg)} asks {@link TeaView#route(Object, Msg)} what the message means. For
 * {@link TeaView.Route.Update} it calls {@link TeaView#update(Object, Msg)} and applies the result;
 * for {@link TeaView.Route.Handled} it returns the command as consumed; for
 * {@link TeaView.Route.Ignore} it returns {@link DispatchResult#ignored()}, and the stack passes the
 * message on. The model is replaced only after {@code update} returned a valid result.</p>
 *
 * <h2>Result Delivery</h2>
 * <p>Every command the host returns - from {@code init}, {@code update}, a
 * {@link TeaView.Route.Handled} route, {@code onSuspend}, {@code onResume} and {@code onExit} - is
 * addressed to the stay that produced it. The host rebuilds each {@link Cmd.Run} and
 * {@link Cmd.Tick} in it, recursively through {@link Cmd.Batch}, so that the message its mapping
 * function returns is wrapped in an envelope naming that stay. The stack offers such an envelope
 * from the top down like any application message; a view that consumes only the messages it
 * knows ignores it, and this host unwraps it and passes the original message to {@code route} -
 * but only while the stay it names is current. As a consequence:</p>
 * <ul>
 *   <li>two hosts of the same {@code TeaView} class never receive each other's results;</li>
 *   <li>a result that arrives after its stay ended - the view was closed, or closed and pushed
 *       again - is consumed by nobody and dropped, so a {@link Cmd#every} animation of a closed
 *       view stops;</li>
 *   <li>the results of the {@code onExit} command, and of a command returned together with
 *       {@link TeaView.Next#closing(Object, Cmd)}, are always dropped;</li>
 *   <li>a result mapped to a {@link Msg.Input} reaches only this host's {@code route}; the stack
 *       does not treat it as input;</li>
 *   <li>messages that did not come from this host's commands - input, resize events, messages
 *       posted to the event loop, results of other views' commands - reach {@code route}
 *       unchanged;</li>
 *   <li>{@link Cmd.None}, {@link Cmd.Quit} and {@link Cmd.SetMouseMode} are returned as the same
 *       instance, and the work of a {@link Cmd.Run} is passed on as the same instance.</li>
 * </ul>
 * <p>The commands of an update that closes the view are executed after the command of
 * {@link TeaView#onExit(Object)} and after the command of the view resumed below, because the
 * stack collects callback commands as the callbacks run and the handler's command only when
 * {@code handle} returns.</p>
 *
 * <h2>Failures</h2>
 * <ul>
 *   <li>A method of the {@code TeaView} that returns {@code null} is reported as a
 *       {@link NullPointerException} whose message names it, for example
 *       {@code "update returned null"}; the model is unchanged.</li>
 *   <li>An exception thrown by the {@code TeaView} propagates unchanged. If it comes directly
 *       from {@code route}, {@code update}, {@code onSuspend} or {@code onResume}, the model
 *       stays the one from before that call. If instead that call had already returned a
 *       transition whose {@link TeaView.Next#closeView()} is {@code true}, the new model is
 *       stored before the view is closed, so an exception from the {@code onExit} that
 *       {@link ViewContext#close()} triggers propagates with the new model already in place, not
 *       the one from before the transition. An exception thrown directly by {@code onExit} - not
 *       through a close triggered by another callback - leaves the model as it was.
 *       If {@code init} fails, the host stays on the stack without a model: it renders nothing,
 *       its {@link #handle(Msg)} throws {@link IllegalStateException}, and its exit calls no
 *       {@code onExit}.</li>
 *   <li>A mapping function of an addressed command that returns {@code null} still yields
 *       {@code null}, so the event loop reports it under its own message, for example
 *       {@code "onSuccess returned null"}.</li>
 *   <li>Entering a host that is already on a stack, and calling a lifecycle method or
 *       {@code handle} on a host that is not on a stack, throws {@link IllegalStateException}.
 *       A host is on at most one stack at a time, and the exception for a second stack reports
 *       that programming error; it does not undo it. As for any callback that throws, the stack
 *       whose {@code onEnter} failed keeps the host as an entry, and because the host cannot
 *       tell which stack calls it, that stack's later callbacks act on the current stay - they
 *       can update its model and end it. Discard that stack: never update, render or change it
 *       again. The stack the host is on is unaffected as long as the rejecting stack is left
 *       alone.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. The host, its model and its {@code TeaView} are confined to the thread
 * running the stack - in an application the event loop thread. No thread check is made.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * sealed interface ConfirmMsg extends Msg {
 *     record Yes() implements ConfirmMsg { }
 *     record No() implements ConfirmMsg { }
 * }
 *
 * enum Answer { OPEN, YES, NO }
 *
 * final class Confirm implements TeaView<Answer, ConfirmMsg> {
 *     @Override
 *     public Next<Answer> init(ViewContext context) {
 *         return Next.of(Answer.OPEN);
 *     }
 *
 *     @Override
 *     public Route<ConfirmMsg> route(Answer model, Msg msg) {
 *         if (msg instanceof Msg.Input(KeyEvent.CharKey(int codePoint, Modifiers modifiers))) {
 *             return Route.update(codePoint == 'y' ? new ConfirmMsg.Yes() : new ConfirmMsg.No());
 *         }
 *         return Route.ignore();
 *     }
 *
 *     @Override
 *     public Next<Answer> update(Answer model, ConfirmMsg msg) {
 *         return switch (msg) {
 *             case ConfirmMsg.Yes yes -> Next.closing(Answer.YES);
 *             case ConfirmMsg.No no -> Next.closing(Answer.NO);
 *         };
 *     }
 *
 *     @Override
 *     public void render(Answer model, ScreenBuffer screen) {
 *         ScreenBuffer box = new ScreenBuffer(24, 1);
 *         box.putString(1, 0, "Delete? y = yes, n = no", Style.DEFAULT.withReverse(true));
 *         Layout.drawCentered(screen, box.toFrame());
 *     }
 *
 *     @Override
 *     public boolean isOpaque() {
 *         return false;
 *     }
 * }
 *
 * // in the route of the view below: open the dialog ...
 * confirm = new TeaViewHost<>(new Confirm());
 * context.stack().push(confirm);
 *
 * // ... and read its outcome exactly once, when this view is resumed
 * @Override
 * public Next<ListModel> onResume(ListModel model) {
 *     if (confirm == null) {
 *         return Next.of(model);
 *     }
 *     Answer answer = confirm.model().orElse(Answer.OPEN);
 *     confirm = null;
 *     boolean delete = answer == Answer.YES;
 *     return delete ? Next.of(model.withoutSelection()) : Next.of(model);
 * }
 * }</pre>
 *
 * @param <M> the model type of the hosted view
 * @param <E> the message type of the hosted view
 * @author Erik Pförtner
 * @see TeaView
 * @see View
 * @see ViewStack
 * @since 0.1.0
 */
public final class TeaViewHost<M, E extends Msg> implements View {

    /**
     * The hosted view; called only on the thread running the stack.
     */
    @NotNull
    private final TeaView<M, E> tea;

    /**
     * The model of the current stay, or the final model of the last stay after exit.
     *
     * <p>{@code null} before the first {@link TeaView#init(ViewContext)} returned, while
     * {@code init} runs, and after {@code init} failed. Confined to the thread running the
     * stack.</p>
     */
    @Nullable
    private M model;

    /**
     * The context of the current stay; {@code null} while the host is not on a stack.
     *
     * <p>It is also the address of every command the host returns during the stay. Confined to the
     * thread running the stack.</p>
     */
    @Nullable
    private ViewContext stay;

    /**
     * Whether {@link TeaView#init(ViewContext)} is running.
     *
     * <p>While it is set, lifecycle callbacks of the stack are recorded instead of being passed to
     * the {@code TeaView}, because no model exists yet. Confined to the thread running the
     * stack.</p>
     */
    private boolean entering;

    /**
     * Whether the view is suspended, as observed from the callbacks that arrived while
     * {@code init} ran.
     *
     * <p>Set by {@link #onSuspend()} and cleared by {@link #onResume()} during {@code init}, so only
     * the net state is applied afterwards. Confined to the thread running the stack.</p>
     */
    private boolean suspendedWhileEntering;

    /**
     * Whether {@link #onExit()} arrived while {@code init} ran.
     *
     * <p>Confined to the thread running the stack.</p>
     */
    private boolean exitedWhileEntering;

    /**
     * Creates a host for a {@code TeaView}.
     *
     * <p>No method of the {@code TeaView} is called; the model is created when the host enters a
     * stack. Until then {@link #model()} is empty.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ViewStack stack = new ViewStack();
     * stack.push(new TeaViewHost<>(new Counter()));
     * }</pre>
     *
     * @param tea the view to host; must not be {@code null}
     * @throws NullPointerException if {@code tea} is {@code null}; the message is {@code "tea"}
     */
    public TeaViewHost(@NotNull final TeaView<M, E> tea) {
        this.tea = Objects.requireNonNull(tea, "tea");
    }

    /**
     * Returns the current model.
     *
     * <p>Present once {@link TeaView#init(ViewContext)} of a stay has returned. It stays present
     * after the view left the stack - it is then the final model of that stay, so a view below can
     * read the outcome of a closed dialog - and is cleared when the host enters a stack again.
     * Empty before the first stay, while {@code init} runs, and after {@code init} failed.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * String status = dialog.model().map(Answer::name).orElse("not answered");
     * }</pre>
     *
     * @return the model, or an empty optional if there is none; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<M> model() {
        return Optional.ofNullable(this.model);
    }

    /**
     * Starts a stay: creates the model through {@link TeaView#init(ViewContext)}.
     *
     * <p>The previous model is cleared first. Lifecycle callbacks the stack makes while
     * {@code init} runs - because {@code init} pushed a view or closed its own view - are applied
     * after {@code init} returned, in this order:</p>
     * <ol>
     *   <li>the command of {@code init};</li>
     *   <li>if the view was removed during {@code init}: the command of
     *       {@link TeaView#onExit(Object)} with the initial model, and nothing else;</li>
     *   <li>otherwise, if the view is still suspended: the result of
     *       {@link TeaView#onSuspend(Object)}, applied like an update, which may close the
     *       view;</li>
     *   <li>otherwise, or afterwards: if {@code init} asked to close and the stay is still current,
     *       the view is closed.</li>
     * </ol>
     * <p>If {@code init} throws or returns {@code null}, the host stays on the stack without a
     * model.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ViewStack stack = new ViewStack();
     * TeaViewHost<CounterModel, CounterMsg> host = new TeaViewHost<>(new Counter());
     * stack.push(host);
     * Cmd started = stack.init();   // calls host.onEnter, which calls Counter.init
     * }</pre>
     *
     * @param context the handle of this stay on the stack; never {@code null}
     * @return the batch of the commands above, addressed to this stay; never {@code null}
     * @throws NullPointerException  if {@code context} is {@code null}, or a method of the
     *                               {@code TeaView} returns {@code null}; the message names it
     * @throws IllegalStateException if the host is already on a stack or is being entered; the
     *                               stack that called this method keeps the host and must be
     *                               discarded, see the class documentation
     */
    @Override
    @NonBlocking
    @NotNull
    public Cmd onEnter(@NotNull final ViewContext context) {
        Objects.requireNonNull(context, "context");
        if (this.stay != null || this.entering) {
            throw new IllegalStateException("the view is already on a view stack");
        }
        this.stay = context;
        this.model = null;
        this.suspendedWhileEntering = false;
        this.exitedWhileEntering = false;
        this.entering = true;
        final TeaView.Next<M> first;
        try {
            first = Objects.requireNonNull(this.tea.init(context), "init returned null");
        } finally {
            this.entering = false;
        }
        final M initial = first.model();
        this.model = initial;
        final List<Cmd> commands = new ArrayList<>(2);
        commands.add(address(first.command(), context));
        if (this.exitedWhileEntering) {
            commands.add(address(Objects.requireNonNull(this.tea.onExit(initial), "onExit returned null"), context));
            return Cmd.batch(commands);
        }
        if (this.suspendedWhileEntering) {
            commands.add(apply(Objects.requireNonNull(this.tea.onSuspend(initial), "onSuspend returned null"),
                    context));
        }
        if (first.closeView() && this.stay == context) {
            context.close();
        }
        return Cmd.batch(commands);
    }

    /**
     * Ends the stay: calls {@link TeaView#onExit(Object)} with the final model.
     *
     * <p>The host counts as off the stack before {@code onExit} is called, also if it throws. The
     * final model stays available through {@link #model()}. If the exit arrives while
     * {@code init} runs, it is recorded and applied by {@link #onEnter(ViewContext)}; if the stay
     * has no model because {@code init} failed, {@code onExit} is not called.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * stack.remove(host);   // calls host.onExit, which calls onExit of the hosted view
     * }</pre>
     *
     * @return the command of {@code onExit}, addressed to the ended stay so its results are
     *         dropped, or {@link Cmd#none()} without a model; never {@code null}
     * @throws IllegalStateException if the host is not on a stack
     * @throws NullPointerException  if {@code onExit} returns {@code null}
     */
    @Override
    @NonBlocking
    @NotNull
    public Cmd onExit() {
        final ViewContext ended = this.stay;
        if (ended == null) {
            throw new IllegalStateException("the view is not on a view stack");
        }
        this.stay = null;
        if (this.entering) {
            this.exitedWhileEntering = true;
            return Cmd.none();
        }
        final M last = this.model;
        if (last == null) {
            return Cmd.none();
        }
        return address(Objects.requireNonNull(this.tea.onExit(last), "onExit returned null"), ended);
    }

    /**
     * Reports that the view is covered: applies {@link TeaView#onSuspend(Object)}.
     *
     * <p>The result is applied like an update: the model is stored, the command addressed, and the
     * view closed if requested. While {@code init} runs the suspension is only recorded; without a
     * model nothing happens.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * stack.push(new TeaViewHost<>(new Confirm()));   // suspends the host below
     * }</pre>
     *
     * @return the command of {@code onSuspend}, addressed to this stay, or {@link Cmd#none()};
     *         never {@code null}
     * @throws IllegalStateException if the host is not on a stack
     * @throws NullPointerException  if {@code onSuspend} returns {@code null}
     */
    @Override
    @NonBlocking
    @NotNull
    public Cmd onSuspend() {
        final ViewContext current = this.stay;
        if (current == null) {
            throw new IllegalStateException("the view is not on a view stack");
        }
        if (this.entering) {
            this.suspendedWhileEntering = true;
            return Cmd.none();
        }
        final M now = this.model;
        if (now == null) {
            return Cmd.none();
        }
        return apply(Objects.requireNonNull(this.tea.onSuspend(now), "onSuspend returned null"), current);
    }

    /**
     * Reports that the view is the top view again: applies {@link TeaView#onResume(Object)}.
     *
     * <p>The result is applied like an update: the model is stored, the command addressed, and the
     * view closed if requested. While {@code init} runs the resumption only cancels a recorded
     * suspension; without a model nothing happens.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * stack.pop();   // resumes the host below
     * }</pre>
     *
     * @return the command of {@code onResume}, addressed to this stay, or {@link Cmd#none()};
     *         never {@code null}
     * @throws IllegalStateException if the host is not on a stack
     * @throws NullPointerException  if {@code onResume} returns {@code null}
     */
    @Override
    @NonBlocking
    @NotNull
    public Cmd onResume() {
        final ViewContext current = this.stay;
        if (current == null) {
            throw new IllegalStateException("the view is not on a view stack");
        }
        if (this.entering) {
            this.suspendedWhileEntering = false;
            return Cmd.none();
        }
        final M now = this.model;
        if (now == null) {
            return Cmd.none();
        }
        return apply(Objects.requireNonNull(this.tea.onResume(now), "onResume returned null"), current);
    }

    /**
     * Routes one message through {@link TeaView#route(Object, Msg)} and, if asked,
     * {@link TeaView#update(Object, Msg)}.
     *
     * <p>A result of one of this host's commands is unwrapped first; if it belongs to a stay that
     * is no longer current it is ignored without calling {@code route}. Then:</p>
     * <ul>
     *   <li>{@link TeaView.Route.Update} - if {@code route} removed the view from the stack, the
     *       message counts as consumed and {@code update} is not called; otherwise the result of
     *       {@code update} is applied: the model is stored, the command addressed and returned as
     *       consumed, and the view closed if requested;</li>
     *   <li>{@link TeaView.Route.Handled} - the command is addressed and returned as consumed;</li>
     *   <li>{@link TeaView.Route.Ignore} - {@link DispatchResult#ignored()}.</li>
     * </ul>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd next = stack.update(new Msg.Input(new KeyEvent.CharKey('+', Modifiers.NONE)));   // reaches handle
     * }</pre>
     *
     * @param msg the message; never {@code null}
     * @return consumed with the addressed command, or ignored; never {@code null}
     * @throws NullPointerException  if {@code msg} is {@code null}, or {@code route} or
     *                               {@code update} returns {@code null}; the message names it
     * @throws IllegalStateException if the host is not on a stack or has no model
     */
    @Override
    @NonBlocking
    @NotNull
    public DispatchResult handle(@NotNull final Msg msg) {
        Objects.requireNonNull(msg, "msg");
        final ViewContext current = this.stay;
        final M now = this.model;
        if (current == null || now == null) {
            throw new IllegalStateException("the view is not on a view stack");
        }
        Msg delivered = msg;
        if (msg instanceof Addressed(ViewContext target, Msg inner)) {
            if (target != current) {
                return DispatchResult.ignored();
            }
            delivered = inner;
        }
        final TeaView.Route<E> route = Objects.requireNonNull(this.tea.route(now, delivered), "route returned null");
        return switch (route) {
            case TeaView.Route.Update<E>(E message) -> {
                // route may have changed the stack: a push suspends this view and may store a new
                // model, a close ends the stay; update works on the model as it is now
                final M latest = this.model;
                if (this.stay != current || latest == null) {
                    yield DispatchResult.consumed();
                }
                final TeaView.Next<M> next =
                        Objects.requireNonNull(this.tea.update(latest, message), "update returned null");
                yield DispatchResult.consumed(apply(next, current));
            }
            case TeaView.Route.Handled<E>(Cmd command) -> DispatchResult.consumed(address(command, current));
            case TeaView.Route.Ignore<E> ignore -> DispatchResult.ignored();
        };
    }

    /**
     * Draws the current model through {@link TeaView#render(Object, ScreenBuffer)}.
     *
     * <p>Without a model - before the first stay's {@code init} returned, or after it failed -
     * nothing is drawn. After the view left the stack a direct call draws the final model; the
     * stack itself never does that.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer screen = new ScreenBuffer(80, 24);
     * stack.render(screen);   // calls host.render for every visible host
     * }</pre>
     *
     * @param screen the buffer to draw into; never {@code null}
     * @throws NullPointerException if {@code screen} is {@code null}
     */
    @Override
    @NonBlocking
    public void render(@NotNull final ScreenBuffer screen) {
        Objects.requireNonNull(screen, "screen");
        final M now = this.model;
        if (now != null) {
            this.tea.render(now, screen);
        }
    }

    /**
     * Returns the answer of {@link TeaView#isModal()}.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * boolean blocksInput = host.isModal();
     * }</pre>
     *
     * @return {@code true} if views below this one receive no input
     */
    @Override
    @Contract(pure = true)
    public boolean isModal() {
        return this.tea.isModal();
    }

    /**
     * Returns the answer of {@link TeaView#isOpaque()}.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * boolean hidesBelow = host.isOpaque();
     * }</pre>
     *
     * @return {@code true} if the views below are not rendered
     */
    @Override
    @Contract(pure = true)
    public boolean isOpaque() {
        return this.tea.isOpaque();
    }

    /**
     * Returns the answer of {@link TeaView#mouseMode()}.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * MouseMode needed = host.mouseMode();
     * }</pre>
     *
     * @return the mouse mode the hosted view needs; never {@code null}
     * @throws NullPointerException if the hosted view returns {@code null}; the message is
     *                              {@code "mouseMode returned null"}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public MouseMode mouseMode() {
        return Objects.requireNonNull(this.tea.mouseMode(), "mouseMode returned null");
    }

    /**
     * Applies a model transition to the stay {@code current}.
     *
     * <p>The model is stored first, so that an {@code onExit} caused by the close sees it. The
     * command is addressed before closing, so it stays addressed to the stay that produced it even
     * though that stay ends. The close happens only if {@code current} is still the current stay;
     * whether {@link ViewContext#close()} removed anything is irrelevant.</p>
     *
     * @param next    the transition to apply; must not be {@code null}
     * @param current the stay the transition belongs to; must not be {@code null}
     * @return the command of {@code next}, addressed to {@code current}; never {@code null}
     * @throws NullPointerException if a callback of the close returns {@code null}
     */
    @NotNull
    private Cmd apply(@NotNull final TeaView.Next<M> next, @NotNull final ViewContext current) {
        this.model = next.model();
        final Cmd command = address(next.command(), current);
        if (next.closeView() && this.stay == current) {
            current.close();
        }
        return command;
    }

    /**
     * Rewrites a command so that every message it produces is addressed to one stay.
     *
     * <p>The switch lists every kind of command without a default branch, so a new kind is a
     * compile error here rather than a command whose results silently escape the addressing.
     * Commands without messages are returned as they are.</p>
     *
     * @param command the command to address; must not be {@code null}
     * @param stay    the stay its messages belong to; must not be {@code null}
     * @return the addressed command; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static Cmd address(@NotNull final Cmd command, @NotNull final ViewContext stay) {
        return switch (command) {
            case Cmd.None none -> none;
            case Cmd.Batch(List<Cmd> commands) -> {
                final List<Cmd> addressed = new ArrayList<>(commands.size());
                for (final Cmd element : commands) {
                    addressed.add(address(element, stay));
                }
                yield Cmd.batch(addressed);
            }
            case Cmd.Run<?> run -> addressRun(run, stay);
            case Cmd.Tick(Duration delay, boolean aligned, Function<? super Instant, ? extends Msg> message) ->
                    new Cmd.Tick(delay, aligned, at -> addressed(message.apply(at), stay));
            case Cmd.Quit quit -> quit;
            case Cmd.SetMouseMode mouseMode -> mouseMode;
        };
    }

    /**
     * Rebuilds a {@link Cmd.Run} whose result messages are addressed to one stay.
     *
     * <p>A generic method so that the wildcard of {@code Run<?>} is captured and the mapping
     * functions are applied without a cast. The work is passed on as the same instance.</p>
     *
     * @param run  the command to rebuild; must not be {@code null}
     * @param stay the stay its messages belong to; must not be {@code null}
     * @param <T>  the result type of the work
     * @return a new command with the same work and wrapping mapping functions; never {@code null}
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    private static <T> Cmd.Run<T> addressRun(@NotNull final Cmd.Run<T> run, @NotNull final ViewContext stay) {
        final Function<? super T, ? extends Msg> onSuccess = run.onSuccess();
        final Function<? super Exception, ? extends Msg> onFailure = run.onFailure();
        return new Cmd.Run<T>(run.work(),
                value -> addressed(onSuccess.apply(value), stay),
                failure -> addressed(onFailure.apply(failure), stay));
    }

    /**
     * Wraps one produced message in the envelope of a stay.
     *
     * <p>{@code null} is passed through so that the event loop reports it under the message of the
     * user's mapping function, for example {@code "onSuccess returned null"}, instead of an
     * exception from the envelope.</p>
     *
     * @param msg  the message a mapping function returned; may be {@code null}
     * @param stay the stay the message belongs to; must not be {@code null}
     * @return the envelope, or {@code null} if {@code msg} is {@code null}
     */
    @Contract(value = "null, _ -> null; !null, _ -> new", pure = true)
    @Nullable
    private static Msg addressed(@Nullable final Msg msg, @NotNull final ViewContext stay) {
        return msg == null ? null : new Addressed(stay, msg);
    }

    /**
     * The envelope of a message produced by a command of a host: the message and the stay it
     * belongs to.
     *
     * <p>The stay's context is compared by identity; it is the address, because a context exists
     * for exactly one stay of one view on one stack. Only the host that created an envelope can
     * unwrap it; to every other view it is an application message of a private type.</p>
     *
     * @param stay the stay the message belongs to; must not be {@code null}
     * @param msg  the message the mapping function returned; must not be {@code null}
     */
    private record Addressed(@NotNull ViewContext stay, @NotNull Msg msg) implements Msg {

        /**
         * Validates the components.
         *
         * @param stay the stay the message belongs to; must not be {@code null}
         * @param msg  the message the mapping function returned; must not be {@code null}
         * @throws NullPointerException if a component is {@code null}; the message names it
         */
        private Addressed {
            Objects.requireNonNull(stay, "stay");
            Objects.requireNonNull(msg, "msg");
        }
    }
}
