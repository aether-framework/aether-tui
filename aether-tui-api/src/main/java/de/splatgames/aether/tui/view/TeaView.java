package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.render.ScreenBuffer;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NonBlocking;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * A view written in the Elm Architecture: an immutable model, a message algebra, a pure update
 * function and a render function of the model.
 *
 * <p>{@link View} leaves the architecture of a view open; {@code TeaView} is the optional,
 * structured way to write one. The state of the view is a single immutable value of type
 * {@code M} - as a rule a record. The messages the view reacts to are values of type {@code E} - as
 * a rule a sealed interface of records extending {@link Msg}, so that {@link #update(Object, Msg)}
 * can switch over them exhaustively. {@code update} computes the next model from the current one
 * and a message, without performing any side effect; the side effects it wants are returned as a
 * {@link Cmd}, which the event loop executes. A {@code TeaView} is stateless with respect to its
 * model: it never stores the model itself. {@link TeaViewHost} holds the current model, is the
 * {@link View} that is placed on the {@link ViewStack}, and calls the methods of this interface.</p>
 *
 * <h2>Lifecycle Mapping</h2>
 * <p>The host translates the callbacks of {@link View} into model transitions:</p>
 * <table class="striped">
 *   <caption>Host callback and the method of this interface it calls</caption>
 *   <thead>
 *     <tr><th scope="col">{@link View} callback of the host</th><th scope="col">{@code TeaView} method</th></tr>
 *   </thead>
 *   <tbody>
 *     <tr><td>{@link View#onEnter(ViewContext)}</td><td>{@link #init(ViewContext)} - a fresh model
 *         for every stay</td></tr>
 *     <tr><td>{@link View#handle(Msg)}</td><td>{@link #route(Object, Msg)}, then
 *         {@link #update(Object, Msg)} if the route asks for it</td></tr>
 *     <tr><td>{@link View#onSuspend()}</td><td>{@link #onSuspend(Object)}</td></tr>
 *     <tr><td>{@link View#onResume()}</td><td>{@link #onResume(Object)}</td></tr>
 *     <tr><td>{@link View#onExit()}</td><td>{@link #onExit(Object)} with the final model</td></tr>
 *     <tr><td>{@link View#render(ScreenBuffer)}</td><td>{@link #render(Object, ScreenBuffer)}</td></tr>
 *     <tr><td>{@link View#isModal()}, {@link View#isOpaque()}, {@link View#mouseMode()}</td>
 *         <td>{@link #isModal()}, {@link #isOpaque()}, {@link #mouseMode()}, unchanged</td></tr>
 *   </tbody>
 * </table>
 *
 * <h2>Message Flow</h2>
 * <ol>
 *   <li>The {@link ViewStack} hands a message to the host, following its routing rules: input to
 *       the input chain, resize events to every view, other messages from the top down until one
 *       view consumes them.</li>
 *   <li>The host asks {@link #route(Object, Msg)} what the message means for this view. The route
 *       is {@link Route.Update} (compute a new model), {@link Route.Handled} (consumed without a
 *       model change) or {@link Route.Ignore} (not for this view; the stack passes it on).</li>
 *   <li>For {@link Route.Update} the host calls {@link #update(Object, Msg)}, stores the model of
 *       the returned {@link Next}, and closes the view if the {@code Next} asks for it.</li>
 *   <li>The host returns the command to the stack, which hands it to the event loop. Every message
 *       that command produces later - the result of {@link Cmd#run} work, the message of a
 *       {@link Cmd#tick} or {@link Cmd#every} - comes back to this view's {@code route}, exactly as
 *       the mapping function returned it.</li>
 * </ol>
 *
 * <h2>Mutable Components</h2>
 * <p>Components such as a {@link FocusRing} with its {@link Focusable} members, a
 * {@link HoverTracker} or a {@link Keymap} are mutable objects. They live in fields of the
 * {@code TeaView} beside the model, and {@link #route(Object, Msg)} is the one place that drives
 * them. As on every view, the keymap is checked before the focus ring, so shortcuts work whatever
 * has focus. A keymap of a TEA view binds messages instead of runnables, and
 * {@link Route#from(DispatchResult)} turns the answer of a focus ring or hover tracker into a
 * route:</p>
 * <pre>{@code
 * @Override
 * public Route<FormMsg> route(FormModel model, Msg msg) {
 *     return switch (msg) {
 *         case FormMsg own -> Route.update(own);
 *         case Msg.Input(KeyEvent key) when keymap.actionFor(key).isPresent() ->
 *                 Route.update(keymap.actionFor(key).orElseThrow());
 *         case Msg.Input(InputEvent event) -> Route.from(focus.dispatch(event));
 *         default -> Route.ignore();
 *     };
 * }
 * }</pre>
 * <p>A component that should change the model reports what happened as a message of the view's
 * own algebra, and the route answers {@link Route#update(Msg)} with it.</p>
 *
 * <h2>Result Delivery</h2>
 * <p>The host addresses every command it returns to the stay on the stack that produced it:</p>
 * <ul>
 *   <li>a result or tick message of such a command reaches only this view, never another view -
 *       not even another host of the same {@code TeaView} class - and only during the stay in
 *       which the command was returned;</li>
 *   <li>a result that arrives after that stay ended - the view was closed, or closed and pushed
 *       again - is dropped; in particular a {@link Cmd#every} animation of a closed view stops,
 *       because its tick never reaches {@code update} to be issued again;</li>
 *   <li>the results of the command returned by {@link #onExit(Object)} are dropped for the same
 *       reason, and so are the results of a command returned together with
 *       {@link Next#closing(Object, Cmd)};</li>
 *   <li>messages that did not come from this view's commands - input, resize events, messages
 *       posted to the event loop, results of commands of other views - reach
 *       {@code route} unchanged;</li>
 *   <li>{@link Cmd#quit()}, {@link Cmd#mouseMode(MouseMode)} and the work of {@link Cmd#run} are
 *       not affected; they run as returned.</li>
 * </ul>
 * <p>Because the results of a closing command are dropped, a view that must wait for its work
 * saves first and closes when the result arrives:</p>
 * <pre>{@code
 * case EditorMsg.Save save -> Next.of(model.withStatus("saving"),
 *         Cmd.run(() -> store.save(model.text()), EditorMsg.Saved::new, EditorMsg.SaveFailed::new));
 * case EditorMsg.Saved saved -> Next.closing(model.withStatus("saved"));
 * }</pre>
 *
 * <h2>Testing</h2>
 * <p>{@link #update(Object, Msg)} is a pure function, so it is tested by calling it directly - no
 * stack, no terminal, no threads:</p>
 * <pre>{@code
 * @Test
 * void incrementAddsOne() {
 *     Next<CounterModel> next = new Counter().update(new CounterModel(1, 0), new CounterMsg.Increment());
 *     assertEquals(TeaView.Next.of(new CounterModel(2, 0)), next);
 * }
 * }</pre>
 *
 * <h2>Thread Safety</h2>
 * <p>Every method is called by the host on the thread running the stack - in an application the
 * event loop thread - and never concurrently. A {@code TeaView} instance is meant to be hosted by
 * one host at a time; this is not enforced, and two hosts sharing one instance share its component
 * fields.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * sealed interface CounterMsg extends Msg {
 *     record Increment() implements CounterMsg { }
 *     record Spin(Instant at) implements CounterMsg { }
 *     record Close() implements CounterMsg { }
 * }
 *
 * record CounterModel(int count, int frame) { }
 *
 * final class Counter implements TeaView<CounterModel, CounterMsg> {
 *     private static final Duration FRAME = Duration.ofMillis(100);
 *
 *     private final Keymap<CounterMsg> keymap = new Keymap<CounterMsg>()
 *             .bind(new KeyEvent.CharKey('+', Modifiers.NONE), "increment", new CounterMsg.Increment())
 *             .bind(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.NONE), "close",
 *                     new CounterMsg.Close());
 *
 *     @Override
 *     public Next<CounterModel> init(ViewContext context) {
 *         return Next.of(new CounterModel(0, 0), Cmd.every(FRAME, CounterMsg.Spin::new));
 *     }
 *
 *     @Override
 *     public Route<CounterMsg> route(CounterModel model, Msg msg) {
 *         return switch (msg) {
 *             case CounterMsg own -> Route.update(own);          // results of this view's commands
 *             case Msg.Input(KeyEvent key) -> keymap.actionFor(key).map(Route::update).orElseGet(Route::ignore);
 *             default -> Route.ignore();
 *         };
 *     }
 *
 *     @Override
 *     public Next<CounterModel> update(CounterModel model, CounterMsg msg) {
 *         return switch (msg) {
 *             case CounterMsg.Increment increment -> Next.of(new CounterModel(model.count() + 1, model.frame()));
 *             case CounterMsg.Spin spin -> Next.of(new CounterModel(model.count(), model.frame() + 1),
 *                     Cmd.every(FRAME, CounterMsg.Spin::new));
 *             case CounterMsg.Close close -> Next.closing(model);
 *         };
 *     }
 *
 *     @Override
 *     public void render(CounterModel model, ScreenBuffer screen) {
 *         String spinner = String.valueOf("|/-\\".charAt(model.frame() % 4));
 *         screen.putString(1, 1, spinner + " count: " + model.count(), AetherContext.current().theme().baseStyle());
 *     }
 * }
 *
 * ViewStack stack = new ViewStack();
 * stack.push(new TeaViewHost<>(new Counter()));
 * try (Terminal terminal = Terminal.open();
 *      EventLoop loop = EventLoop.builder(terminal).build()) {
 *     loop.run(stack);
 * }
 * }</pre>
 *
 * @param <M> the model type: a non-null immutable value, as a rule a record
 * @param <E> the message type of this view, as a rule a sealed interface of records
 * @author Erik Pförtner
 * @see TeaViewHost
 * @see View
 * @see Cmd
 * @since 0.1.0
 */
public interface TeaView<M, E extends Msg> {

    /**
     * Creates the model of a new stay on the stack.
     *
     * <p>Called once per stay, when the host enters the stack. A view that is closed and pushed
     * again starts over with a fresh model. The returned {@link Next} carries the initial model
     * and the command entering causes - for example loading data or starting an animation - and
     * may ask to close the view right away.</p>
     *
     * <p>{@code context} belongs to this stay only; an implementation may keep it in a field to
     * push views or read the screen size from {@link #route(Object, Msg)}. {@code init} may change
     * the stack: a view it pushes suspends this view, which the host reports through
     * {@link #onSuspend(Object)} once the initial model exists; if it closes its own view through
     * {@code context.close()}, the host calls {@link #onExit(Object)} with the initial model and
     * ignores any close request of the returned {@code Next}. Prefer
     * {@link Next#closing(Object)} over {@code context.close()} to close.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Next<SettingsModel> init(ViewContext context) {
     *     this.context = context;
     *     return Next.of(SettingsModel.loading(), Cmd.run(store::load, SettingsMsg.Loaded::new,
     *             SettingsMsg.LoadFailed::new));
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>A {@code null} result is reported by the host as a {@link NullPointerException} with the
     * message {@code "init returned null"}; the host then has no model.</p>
     *
     * @param context the handle of this stay on the stack; never {@code null}
     * @return the initial model of this stay, the command entering causes, and whether to close;
     *         must not be {@code null}
     */
    @NonBlocking
    @NotNull
    Next<M> init(@NotNull final ViewContext context);

    /**
     * Decides what an incoming message means for this view.
     *
     * <p>Called for every message the stack hands the view, with the current model. The answer
     * is one of:</p>
     * <ul>
     *   <li>{@link Route#update(Msg)} - the message is consumed and
     *       {@link #update(Object, Msg)} computes the next model from it;</li>
     *   <li>{@link Route#handled(Cmd)} - the message is consumed without a model change, typically
     *       because a mutable component handled input; {@link Route#from(DispatchResult)} adapts
     *       the result of a {@link FocusRing}, {@link HoverTracker} or {@link Keymap};</li>
     *   <li>{@link Route#ignore()} - the message is not for this view; the stack passes input on to
     *       the view below a non-modal view and other messages to the views below.</li>
     * </ul>
     *
     * <p>The messages that arrive are: {@link Msg.Input} of keys, pastes and mouse events, as the
     * stack routes input; {@link Msg.Input} of resize events; the results and tick messages of this
     * view's own commands, exactly as their mapping functions returned them; and messages that did
     * not come from this view's commands, such as messages posted to the event loop. A route that
     * forgets to answer {@code Route.update} for the view's own messages silently drops the
     * results of its commands.</p>
     *
     * <p>{@code route} is the one step allowed to change mutable component state and to change the
     * stack through a kept {@link ViewContext}. It cannot replace the model. If it closes its own
     * view and answers {@code Route.update}, {@code update} is not called.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Route<CounterMsg> route(CounterModel model, Msg msg) {
     *     return switch (msg) {
     *         case CounterMsg own -> Route.update(own);
     *         case Msg.Input(KeyEvent key) -> keymap.actionFor(key).map(Route::update).orElseGet(Route::ignore);
     *         default -> Route.ignore();
     *     };
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>A {@code null} result is reported by the host as a {@link NullPointerException} with the
     * message {@code "route returned null"}; the model is unchanged.</p>
     *
     * @param model the current model; never {@code null}
     * @param msg   the message the stack delivered, with this view's own results unwrapped; never
     *              {@code null}
     * @return what to do with the message; must not be {@code null}
     */
    @NonBlocking
    @NotNull
    Route<E> route(@NotNull final M model, @NotNull final Msg msg);

    /**
     * Computes the next model from the current model and one message.
     *
     * <p>A pure function: the result depends only on the arguments. No I/O, no clock, no threads,
     * no stack changes and no mutation of components - every side effect is described by the
     * returned command and performed by the event loop. The host calls {@code update} only for a
     * message {@link #route(Object, Msg)} answered with {@link Route#update(Msg)}, stores the
     * returned model and, if {@link Next#closeView()} is set, closes the view.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Next<CounterModel> update(CounterModel model, CounterMsg msg) {
     *     return switch (msg) {
     *         case CounterMsg.Increment increment -> Next.of(new CounterModel(model.count() + 1, model.frame()));
     *         case CounterMsg.Spin spin -> Next.of(new CounterModel(model.count(), model.frame() + 1),
     *                 Cmd.every(FRAME, CounterMsg.Spin::new));
     *         case CounterMsg.Close close -> Next.closing(model);
     *     };
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>A {@code null} result is reported by the host as a {@link NullPointerException} with the
     * message {@code "update returned null"}. If {@code update} throws or returns {@code null}, the
     * host keeps the previous model.</p>
     *
     * @param model the current model; never {@code null}
     * @param msg   the message {@link #route(Object, Msg)} chose; never {@code null}
     * @return the next model, the command to execute, and whether to close; must not be
     *         {@code null}
     */
    @NonBlocking
    @Contract(pure = true)
    @NotNull
    Next<M> update(@NotNull final M model, @NotNull final E msg);

    /**
     * Draws the model.
     *
     * <p>{@code screen} is the full-screen buffer of the terminal's size (possibly {@code 0 x 0}).
     * The view draws the model and the state of its components into it; an opaque view draws the
     * whole screen, a non-opaque view only its own part. The method must not change the stack -
     * the stack throws {@link IllegalStateException} - and must not keep the buffer, which is valid
     * only during the call. The host does not call it while it has no model.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public void render(CounterModel model, ScreenBuffer screen) {
     *     Style style = AetherContext.current().theme().baseStyle();
     *     screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", style));
     *     screen.putString(1, 1, "count: " + model.count(), style.withBold(true));
     * }
     * }</pre>
     *
     * @param model  the current model; never {@code null}
     * @param screen the buffer to draw into; never {@code null}
     */
    @NonBlocking
    void render(@NotNull final M model, @NotNull final ScreenBuffer screen);

    /**
     * Computes the model transition when the view is covered by another view.
     *
     * <p>{@link #onSuspend(Object)} and {@link #onResume(Object)} strictly alternate during a stay.
     * A typical use is ending a hover, because a covered view receives no mouse events. The
     * returned {@link Next} is applied like the result of {@code update}, including a close
     * request. The default returns {@code Next.of(model)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Next<DialogModel> onSuspend(DialogModel model) {
     *     return Next.of(model, hover.clear());
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>A {@code null} result is reported by the host as a {@link NullPointerException} with the
     * message {@code "onSuspend returned null"}.</p>
     *
     * @param model the current model; never {@code null}
     * @return the next model, the command suspending causes, and whether to close; must not be
     *         {@code null}
     */
    @NonBlocking
    @NotNull
    default Next<M> onSuspend(@NotNull final M model) {
        return Next.of(model);
    }

    /**
     * Computes the model transition when the view has become the top view again.
     *
     * <p>The returned {@link Next} is applied like the result of {@code update}, including a close
     * request. The default returns {@code Next.of(model)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Next<SettingsModel> onResume(SettingsModel model) {
     *     return Next.of(model.withStatus("refreshing"),
     *             Cmd.run(store::load, SettingsMsg.Loaded::new, SettingsMsg.LoadFailed::new));
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>A {@code null} result is reported by the host as a {@link NullPointerException} with the
     * message {@code "onResume returned null"}.</p>
     *
     * @param model the current model; never {@code null}
     * @return the next model, the command resuming causes, and whether to close; must not be
     *         {@code null}
     */
    @NonBlocking
    @NotNull
    default Next<M> onResume(@NotNull final M model) {
        return Next.of(model);
    }

    /**
     * Returns the command the view causes when it has left the stack.
     *
     * <p>{@code model} is the final model of the stay. The returned command is executed - its work
     * runs, a quit quits - but no result or tick message of it is delivered to anyone, because the
     * stay it belongs to has ended. A typical use is a fire-and-forget save. Closing is not
     * expressible here: the view is already gone. The default returns {@link Cmd#none()}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onExit(EditorModel model) {
     *     // fire and forget: neither DraftSaved nor DraftFailed will reach this view
     *     return Cmd.run(() -> drafts.save(model.text()), EditorMsg.DraftSaved::new, EditorMsg.DraftFailed::new);
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>A {@code null} result is reported by the host as a {@link NullPointerException} with the
     * message {@code "onExit returned null"}.</p>
     *
     * @param model the final model of the stay; never {@code null}
     * @return the command leaving causes; must not be {@code null}
     */
    @NonBlocking
    @NotNull
    default Cmd onExit(@NotNull final M model) {
        return Cmd.none();
    }

    /**
     * Returns whether input stops at this view.
     *
     * <p>Same meaning as {@link View#isModal()}; the host forwards the answer unchanged. The stack
     * may ask before the first {@link #init(ViewContext)}, so the answer cannot depend on the
     * model; it may change over time through the view's own fields and must not throw. The default
     * is {@code true}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public boolean isModal() {
     *     return false;   // a toast: keys go on to the view below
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
     * <p>Same meaning as {@link View#isOpaque()}; the host forwards the answer unchanged. Like
     * {@link #isModal()} it takes no model and must not throw. The default is {@code true}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public boolean isOpaque() {
     *     return false;   // a dialog drawn over the current screen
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
     * <p>Same meaning as {@link View#mouseMode()}; the host forwards the answer unchanged. Like
     * {@link #isModal()} it takes no model and must not throw. The default is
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
     * <h4>Field-Level Diagnostics</h4>
     * <p>A {@code null} result is reported by the host as a {@link NullPointerException} with the
     * message {@code "mouseMode returned null"}.</p>
     *
     * @return the mouse mode this view needs; must not be {@code null}
     */
    @Contract(pure = true)
    @NotNull
    default MouseMode mouseMode() {
        return MouseMode.OFF;
    }

    /**
     * The outcome of a model transition: the next model, the command to execute, and whether the
     * view closes.
     *
     * <p>Returned by {@link TeaView#init(ViewContext)}, {@link TeaView#update(Object, Msg)},
     * {@link TeaView#onSuspend(Object)} and {@link TeaView#onResume(Object)}. The factories cover
     * the common shapes:</p>
     * <ul>
     *   <li>{@link #of(Object)} - a new model, nothing else;</li>
     *   <li>{@link #of(Object, Cmd)} - a new model and a command;</li>
     *   <li>{@link #closing(Object)} - a final model, then close the view;</li>
     *   <li>{@link #closing(Object, Cmd)} - a final model and a command, then close the view.</li>
     * </ul>
     *
     * <h2>Closing</h2>
     * <p>When {@link #closeView()} is {@code true}, the host stores the model and then removes its
     * view from the stack synchronously, through {@link ViewContext#close()}: the view's
     * {@link TeaView#onExit(Object)} runs with this model, and the view below is resumed if the
     * view was on top. The request is ignored if the view is no longer on the stack. The results of
     * {@link #command()} are dropped, because the stay that produced it has ended.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * TeaView.Next<CounterModel> next = TeaView.Next.of(new CounterModel(1, 0), Cmd.quit());
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable if {@code M} is. Equality is record equality; commands compare by their own
     * record equality, which compares functions by identity.</p>
     *
     * @param model     the next model; must not be {@code null}
     * @param command   the command to execute; {@link Cmd#none()} for nothing; must not be
     *                  {@code null}
     * @param closeView whether the host closes its view after storing the model
     * @param <M>       the model type
     */
    record Next<M>(@NotNull M model, @NotNull Cmd command, boolean closeView) {

        /**
         * Validates the components.
         *
         * <p>{@code model} is checked before {@code command}.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * TeaView.Next<String> next = new TeaView.Next<>("done", Cmd.none(), true);
         * }</pre>
         *
         * @param model     the next model; must not be {@code null}
         * @param command   the command to execute; must not be {@code null}
         * @param closeView whether the host closes its view after storing the model
         * @throws NullPointerException if {@code model} or {@code command} is {@code null}; the
         *                              message names the component
         */
        public Next {
            Objects.requireNonNull(model, "model");
            Objects.requireNonNull(command, "command");
        }

        /**
         * Returns a transition to {@code model} without a command, keeping the view open.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * case CounterMsg.Increment increment -> Next.of(new CounterModel(model.count() + 1, model.frame()));
         * }</pre>
         *
         * @param model the next model; must not be {@code null}
         * @param <M>   the model type
         * @return a new {@code Next} with {@link Cmd#none()} and {@code closeView == false}; never
         *         {@code null}
         * @throws NullPointerException if {@code model} is {@code null}; the message is
         *                              {@code "model"}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public static <M> Next<M> of(@NotNull final M model) {
            return new Next<>(model, Cmd.none(), false);
        }

        /**
         * Returns a transition to {@code model} with a command, keeping the view open.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * case CounterMsg.Load load -> Next.of(model.withLoading(true),
         *         Cmd.run(store::load, CounterMsg.Loaded::new, CounterMsg.LoadFailed::new));
         * }</pre>
         *
         * @param model   the next model; must not be {@code null}
         * @param command the command to execute; must not be {@code null}
         * @param <M>     the model type
         * @return a new {@code Next} with {@code closeView == false}; never {@code null}
         * @throws NullPointerException if an argument is {@code null}; the message names it
         */
        @Contract(value = "_, _ -> new", pure = true)
        @NotNull
        public static <M> Next<M> of(@NotNull final M model, @NotNull final Cmd command) {
            return new Next<>(model, command, false);
        }

        /**
         * Returns a transition to a final {@code model} that closes the view, without a command.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * case DialogMsg.Cancel cancel -> Next.closing(model.withAnswer(Answer.CANCELED));
         * }</pre>
         *
         * @param model the final model of the stay; must not be {@code null}
         * @param <M>   the model type
         * @return a new {@code Next} with {@link Cmd#none()} and {@code closeView == true}; never
         *         {@code null}
         * @throws NullPointerException if {@code model} is {@code null}; the message is
         *                              {@code "model"}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        public static <M> Next<M> closing(@NotNull final M model) {
            return new Next<>(model, Cmd.none(), true);
        }

        /**
         * Returns a transition to a final {@code model} that closes the view after issuing a
         * command.
         *
         * <p>The command is executed, but its results are dropped because the stay ends; use it for
         * commands whose effect matters, not their answer, such as {@link Cmd#quit()}.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * case ConfirmMsg.Yes yes -> Next.closing(model, Cmd.quit());
         * }</pre>
         *
         * @param model   the final model of the stay; must not be {@code null}
         * @param command the command to execute; must not be {@code null}
         * @param <M>     the model type
         * @return a new {@code Next} with {@code closeView == true}; never {@code null}
         * @throws NullPointerException if an argument is {@code null}; the message names it
         */
        @Contract(value = "_, _ -> new", pure = true)
        @NotNull
        public static <M> Next<M> closing(@NotNull final M model, @NotNull final Cmd command) {
            return new Next<>(model, command, true);
        }
    }

    /**
     * What a view does with one incoming message: update the model, count it as handled, or pass
     * it on.
     *
     * <p>Returned by {@link TeaView#route(Object, Msg)}. The interface is sealed:</p>
     * <ul>
     *   <li>{@link Update} ({@link #update(Msg)}) - consumed; {@link TeaView#update(Object, Msg)}
     *       computes the next model from {@link Update#message()};</li>
     *   <li>{@link Handled} ({@link #handled(Cmd)}) - consumed without a model change;
     *       {@link Handled#command()} is executed;</li>
     *   <li>{@link Ignore} ({@link #ignore()}) - not consumed; the stack passes the message
     *       on.</li>
     * </ul>
     * <p>{@link #from(DispatchResult)} adapts the answer of a mutable component.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * Route<CounterMsg> route = keymap.actionFor(key).map(Route::update).orElseGet(Route::ignore);
     * String outcome = switch (route) {
     *     case TeaView.Route.Update<CounterMsg>(CounterMsg message) -> "update with " + message;
     *     case TeaView.Route.Handled<CounterMsg>(Cmd command) -> "handled, then " + command;
     *     case TeaView.Route.Ignore<CounterMsg> ignore -> "passed on";
     * };
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>All cases are immutable records if their message is immutable.</p>
     *
     * @param <E> the message type of the view
     */
    sealed interface Route<E extends Msg> permits Route.Update, Route.Handled, Route.Ignore {

        /**
         * Returns the route that passes a message to {@link TeaView#update(Object, Msg)}.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * case CounterMsg own -> Route.update(own);
         * }</pre>
         *
         * @param message the message for {@code update}; must not be {@code null}
         * @param <E>     the message type of the view
         * @return a new {@link Update} carrying {@code message}; never {@code null}
         * @throws NullPointerException if {@code message} is {@code null}; the message is
         *                              {@code "message"}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        static <E extends Msg> Route<E> update(@NotNull final E message) {
            return new Update<>(message);
        }

        /**
         * Returns the route that consumes a message without changing the model.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * case Msg.Input(KeyEvent key) when key.equals(OPEN_HELP) -> {
         *     context.stack().push(new TeaViewHost<>(new Help()));
         *     yield Route.handled(Cmd.none());
         * }
         * }</pre>
         *
         * @param command the command the handling caused; {@link Cmd#none()} for nothing; must not
         *                be {@code null}
         * @param <E>     the message type of the view
         * @return a new {@link Handled} carrying {@code command}; never {@code null}
         * @throws NullPointerException if {@code command} is {@code null}; the message is
         *                              {@code "command"}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        static <E extends Msg> Route<E> handled(@NotNull final Cmd command) {
            return new Handled<>(command);
        }

        /**
         * Returns the route that passes a message on to the next view.
         *
         * <p>Every call returns a new instance; all instances are equal.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * default -> Route.ignore();
         * }</pre>
         *
         * @param <E> the message type of the view
         * @return a new {@link Ignore}; never {@code null}
         */
        @Contract(value = "-> new", pure = true)
        @NotNull
        static <E extends Msg> Route<E> ignore() {
            return new Ignore<>();
        }

        /**
         * Adapts the answer of a mutable component to a route.
         *
         * <p>{@link DispatchResult.Consumed} becomes {@link Handled} with the same command -
         * {@link DispatchResult#consumed()} therefore becomes {@code Handled} with
         * {@link Cmd#none()}, still consumed; {@link DispatchResult.Ignored} becomes
         * {@link Ignore}. Use it with {@link FocusRing#dispatch}, {@link HoverTracker#handle} and
         * {@link Keymap#dispatch}.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * case Msg.Input(InputEvent event) -> Route.from(focus.dispatch(event));
         * }</pre>
         *
         * @param result the answer of the component; must not be {@code null}
         * @param <E>    the message type of the view
         * @return a new {@link Handled} for a consumed result, a new {@link Ignore} for an ignored
         *         one; never {@code null}
         * @throws NullPointerException if {@code result} is {@code null}; the message is
         *                              {@code "result"}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        static <E extends Msg> Route<E> from(@NotNull final DispatchResult result) {
            Objects.requireNonNull(result, "result");
            return switch (result) {
                case DispatchResult.Consumed(Cmd command) -> new Handled<>(command);
                case DispatchResult.Ignored ignored -> new Ignore<>();
            };
        }

        /**
         * The route that consumes a message and passes it to {@link TeaView#update(Object, Msg)}.
         *
         * <h2>Example</h2>
         * <pre>{@code
         * TeaView.Route<CounterMsg> route = new TeaView.Route.Update<>(new CounterMsg.Increment());
         * }</pre>
         *
         * <h2>Thread Safety</h2>
         * <p>Immutable if {@code message} is.</p>
         *
         * @param message the message for {@code update}; must not be {@code null}
         * @param <E>     the message type of the view
         */
        record Update<E extends Msg>(@NotNull E message) implements Route<E> {

            /**
             * Validates the message.
             *
             * <h4>Example</h4>
             * <pre>{@code
             * TeaView.Route.Update<CounterMsg> update = new TeaView.Route.Update<>(new CounterMsg.Increment());
             * }</pre>
             *
             * @param message the message for {@code update}; must not be {@code null}
             * @throws NullPointerException if {@code message} is {@code null}; the message is
             *                              {@code "message"}
             */
            public Update {
                Objects.requireNonNull(message, "message");
            }
        }

        /**
         * The route that consumes a message without changing the model.
         *
         * <h2>Example</h2>
         * <pre>{@code
         * TeaView.Route<CounterMsg> route = new TeaView.Route.Handled<>(Cmd.none());
         * }</pre>
         *
         * <h2>Thread Safety</h2>
         * <p>Immutable.</p>
         *
         * @param command the command the handling caused; must not be {@code null}
         * @param <E>     the message type of the view
         */
        record Handled<E extends Msg>(@NotNull Cmd command) implements Route<E> {

            /**
             * Validates the command.
             *
             * <h4>Example</h4>
             * <pre>{@code
             * TeaView.Route.Handled<CounterMsg> handled = new TeaView.Route.Handled<>(Cmd.quit());
             * }</pre>
             *
             * @param command the command the handling caused; must not be {@code null}
             * @throws NullPointerException if {@code command} is {@code null}; the message is
             *                              {@code "command"}
             */
            public Handled {
                Objects.requireNonNull(command, "command");
            }
        }

        /**
         * The route that passes a message on to the next view.
         *
         * <p>All instances are equal.</p>
         *
         * <h2>Example</h2>
         * <pre>{@code
         * boolean passedOn = TeaView.Route.<CounterMsg>ignore() instanceof TeaView.Route.Ignore;   // true
         * }</pre>
         *
         * <h2>Thread Safety</h2>
         * <p>Immutable.</p>
         *
         * @param <E> the message type of the view
         */
        record Ignore<E extends Msg>() implements Route<E> {
        }
    }
}
