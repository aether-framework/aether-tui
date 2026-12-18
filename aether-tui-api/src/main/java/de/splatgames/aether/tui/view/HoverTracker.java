package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.input.MouseEvent;
import org.jetbrains.annotations.CheckReturnValue;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Turns a view's stream of mouse events into hover enter, hover exit and click calls on its
 * {@link Hoverable} components.
 *
 * <p>A tracker belongs to one view. The view registers its hoverable components and hands every
 * mouse event to {@link #handle(MouseEvent)}. The tracker remembers which target the pointer is
 * over, so each component learns about entering and leaving exactly once, however many motion
 * events arrive in between.</p>
 *
 * <h2>How an Event Is Handled</h2>
 * <ol>
 *   <li>Hit test: the targets are tested from the last registered to the first, and the first
 *       whose {@link Hoverable#contains(int, int)} is {@code true} is the target. Later
 *       registrations are drawn on top, so they win where targets overlap. Nothing changes before
 *       the hit test has finished; if {@code contains} throws, the exception propagates and the
 *       hover state is unchanged.</li>
 *   <li>If the target is not the hovered component: the old one's {@link Hoverable#onHoverExit()}
 *       runs, the target becomes hovered, and its {@link Hoverable#onHoverEnter()} runs.</li>
 *   <li>If the event is a {@link MouseEvent.Action#PRESS} over a target, the target's
 *       {@link Hoverable#onClick(MouseEvent)} runs.</li>
 *   <li>The result is {@link DispatchResult#ignored()} if the pointer is over no target and the
 *       hover did not change; otherwise it is consumed with the batch of the callbacks'
 *       commands.</li>
 * </ol>
 * <p>Every action updates hover - motion, drag, press, release and wheel steps all carry a
 * position.</p>
 *
 * <h2>Covered Views</h2>
 * <p>A view that is covered by another view stops receiving mouse input, so its hovered component
 * would stay highlighted. Call {@link #clear()} from {@link View#onSuspend()} to end the hover.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. A tracker is confined to one thread at a time - in an application the event
 * loop thread, where its view runs. Other threads post a message instead of changing it. No thread
 * check is made; only the re-entrancy guard for callbacks is enforced: every mutator throws
 * {@link IllegalStateException} while a target callback runs.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * final class ConfirmDialog implements View {
 *     private final Button yes = new Button("Yes");
 *     private final Button no = new Button("No");
 *     private final HoverTracker hover = new HoverTracker();
 *
 *     ConfirmDialog() {
 *         hover.register(yes);
 *         hover.register(no);
 *     }
 *
 *     @Override
 *     public MouseMode mouseMode() {
 *         return MouseMode.ALL_MOTION;
 *     }
 *
 *     @Override
 *     public Cmd onSuspend() {
 *         return hover.clear();
 *     }
 *
 *     @Override
 *     public DispatchResult handle(Msg msg) {
 *         if (msg instanceof Msg.Input(MouseEvent mouse)) {
 *             return hover.handle(mouse);
 *         }
 *         return DispatchResult.ignored();
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         Region box = Layout.center(new Region(0, 0, screen.width(), screen.height()), 20, 3);
 *         yes.bounds = Layout.place(box, 7, 1, Align.START, Align.END);
 *         no.bounds = Layout.place(box, 6, 1, Align.END, Align.END);
 *         yes.render(screen);
 *         no.render(screen);
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Hoverable
 * @see View#mouseMode()
 * @since 0.1.0
 */
public final class HoverTracker {

    /**
     * The registered targets in registration order; later targets are drawn on top.
     *
     * <p>Membership is tested by identity. Confined to the tracker's thread.</p>
     */
    @NotNull
    private final List<Hoverable> targets = new ArrayList<>();

    /**
     * The target the pointer is over, or {@code null} if it is over none.
     *
     * <p>Always a registered target when not {@code null}.</p>
     */
    @Nullable
    private Hoverable hovered;

    /**
     * Whether a target callback is running; mutators throw while it is set.
     *
     * <p>Set around each callback and cleared in a {@code finally}, so a throwing callback does
     * not leave the tracker locked.</p>
     */
    private boolean notifying;

    /**
     * Creates a tracker without targets.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * HoverTracker hover = new HoverTracker();
     * }</pre>
     */
    public HoverTracker() {
    }

    /**
     * Registers a target on top of the ones registered before.
     *
     * <p>No callback runs: the pointer position is unknown until the next mouse event.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * hover.register(saveButton);
     * hover.register(cancelButton);
     * }</pre>
     *
     * @param target the component to track; must not be {@code null}
     * @throws NullPointerException     if {@code target} is {@code null}
     * @throws IllegalArgumentException if {@code target} is already registered; the message is
     *                                  {@code "already registered"}
     * @throws IllegalStateException    if called from a callback of this tracker
     */
    public void register(@NotNull final Hoverable target) {
        Objects.requireNonNull(target, "target");
        requireNotNotifying();
        if (indexOf(target) >= 0) {
            throw new IllegalArgumentException("already registered");
        }
        this.targets.add(target);
    }

    /**
     * Stops tracking a target.
     *
     * <p>If the target is hovered, its {@link Hoverable#onHoverExit()} runs first, while it is
     * still registered and hovered; then it is removed and nothing is hovered.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd cmd = hover.unregister(deleteButton);   // the button is no longer shown
     * }</pre>
     *
     * @param target the component to stop tracking; must not be {@code null}
     * @return the command of {@code onHoverExit} if it ran, else {@link Cmd#none()}; never
     *         {@code null}
     * @throws NullPointerException  if {@code target} is {@code null}, or {@code onHoverExit}
     *                               returns {@code null}
     * @throws IllegalStateException if called from a callback of this tracker
     */
    @SuppressWarnings("ReferenceEquality")
    @CheckReturnValue
    @NotNull
    public Cmd unregister(@NotNull final Hoverable target) {
        Objects.requireNonNull(target, "target");
        requireNotNotifying();
        final int index = indexOf(target);
        if (index < 0) {
            return Cmd.none();
        }
        Cmd exit = Cmd.none();
        if (this.hovered == target) {
            exit = call(target::onHoverExit, "onHoverExit returned null");
            this.hovered = null;
        }
        this.targets.remove(index);
        return exit;
    }

    /**
     * Ends the current hover without unregistering anything.
     *
     * <p>If a target is hovered, its {@link Hoverable#onHoverExit()} runs and then nothing is
     * hovered. The next mouse event over a target enters it again. Call it from
     * {@link View#onSuspend()}, when the view stops receiving mouse events.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onSuspend() {
     *     return hover.clear();
     * }
     * }</pre>
     *
     * @return the command of {@code onHoverExit} if it ran, else {@link Cmd#none()}; never
     *         {@code null}
     * @throws NullPointerException  if {@code onHoverExit} returns {@code null}
     * @throws IllegalStateException if called from a callback of this tracker
     */
    @CheckReturnValue
    @NotNull
    public Cmd clear() {
        requireNotNotifying();
        final Hoverable previous = this.hovered;
        if (previous == null) {
            return Cmd.none();
        }
        final Cmd exit = call(previous::onHoverExit, "onHoverExit returned null");
        this.hovered = null;
        return exit;
    }

    /**
     * Updates the hover state for a mouse event and runs the resulting callbacks.
     *
     * <p>See the class documentation for the steps. Callbacks run in the order exit, enter, click,
     * and their commands are batched in that order.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public DispatchResult handle(Msg msg) {
     *     if (msg instanceof Msg.Input(MouseEvent mouse)) {
     *         return hover.handle(mouse);
     *     }
     *     return DispatchResult.ignored();
     * }
     * }</pre>
     *
     * @param event the mouse event; must not be {@code null}
     * @return {@link DispatchResult#ignored()} if the pointer is over no target and the hover did
     *         not change, else a consumed result with the callbacks' commands; never {@code null}
     * @throws NullPointerException  if {@code event} is {@code null}, or a callback returns
     *                               {@code null} (the message names the callback)
     * @throws IllegalStateException if called from a callback of this tracker
     */
    @SuppressWarnings("ReferenceEquality")
    @CheckReturnValue
    @NotNull
    public DispatchResult handle(@NotNull final MouseEvent event) {
        Objects.requireNonNull(event, "event");
        requireNotNotifying();
        Hoverable target = null;
        for (int index = this.targets.size() - 1; index >= 0; index--) {
            final Hoverable candidate = this.targets.get(index);
            if (candidate.contains(event.x(), event.y())) {
                target = candidate;
                break;
            }
        }
        final Hoverable previous = this.hovered;
        final boolean changed = target != previous;
        Cmd exit = Cmd.none();
        Cmd enter = Cmd.none();
        if (changed) {
            if (previous != null) {
                exit = call(previous::onHoverExit, "onHoverExit returned null");
            }
            this.hovered = target;
            if (target != null) {
                enter = call(target::onHoverEnter, "onHoverEnter returned null");
            }
        }
        Cmd click = Cmd.none();
        if (target != null && event.action() == MouseEvent.Action.PRESS) {
            final Hoverable pressed = target;
            click = call(() -> pressed.onClick(event), "onClick returned null");
        }
        if (target == null && !changed) {
            return DispatchResult.ignored();
        }
        return DispatchResult.consumed(Cmd.batch(exit, enter, click));
    }

    /**
     * Returns the target the pointer is over.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * boolean overSave = hover.hovered().orElse(null) == saveButton;
     * }</pre>
     *
     * @return the hovered target, or an empty optional; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<Hoverable> hovered() {
        return Optional.ofNullable(this.hovered);
    }

    /**
     * Returns the registered targets in registration order.
     *
     * <p>The list is a snapshot: later registrations do not affect it.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * int count = hover.targets().size();
     * }</pre>
     *
     * @return an unmodifiable snapshot of the targets; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<Hoverable> targets() {
        return List.copyOf(this.targets);
    }

    /**
     * Returns whether no target is registered.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new HoverTracker().isEmpty();   // true
     * }</pre>
     *
     * @return {@code true} if no target is registered
     */
    @Contract(pure = true)
    public boolean isEmpty() {
        return this.targets.isEmpty();
    }

    /**
     * Runs one target callback under the re-entrancy guard and rejects a {@code null} command.
     *
     * <p>One helper for all four callbacks so that the guard is set and cleared the same way
     * everywhere.</p>
     *
     * @param callback the callback to run; must not be {@code null}
     * @param message  the message of the {@link NullPointerException} for a {@code null} result;
     *                 must not be {@code null}
     * @return the callback's command; never {@code null}
     * @throws NullPointerException if the callback returns {@code null}
     */
    @NotNull
    private Cmd call(@NotNull final Supplier<Cmd> callback, @NotNull final String message) {
        this.notifying = true;
        try {
            return Objects.requireNonNull(callback.get(), message);
        } finally {
            this.notifying = false;
        }
    }

    /**
     * Rejects a change of the tracker from inside a target callback.
     *
     * @throws IllegalStateException if a callback of this tracker is running
     */
    private void requireNotNotifying() {
        if (this.notifying) {
            throw new IllegalStateException("the hover tracker must not change while notifying a target");
        }
    }

    /**
     * Returns the index of a target, compared by identity.
     *
     * @param target the component to look for; must not be {@code null}
     * @return the index of this exact instance, or {@code -1} if it is not registered
     */
    @SuppressWarnings("ReferenceEquality")
    private int indexOf(@NotNull final Hoverable target) {
        for (int index = 0; index < this.targets.size(); index++) {
            if (this.targets.get(index) == target) {
                return index;
            }
        }
        return -1;
    }
}
