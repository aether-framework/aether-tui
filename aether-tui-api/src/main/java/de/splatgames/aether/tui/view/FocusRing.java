package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.input.ResizeEvent;
import org.jetbrains.annotations.CheckReturnValue;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The ordered focusable components of one view, exactly one of which has the keyboard focus
 * whenever the ring is not empty.
 *
 * <p>A focus ring is the second stage of input routing: {@link ViewStack} decides which view
 * receives input, and the view hands it to its ring with {@link #dispatch(InputEvent)}, which
 * decides which component receives it. The ring belongs to its view and keeps its state while the
 * view is covered by another one, so the same component has focus again when the view returns to
 * the top.</p>
 *
 * <h2>Operations</h2>
 * <ul>
 *   <li>{@link #add(Focusable)}, {@link #remove(Focusable)} - change the members; the first
 *       member added receives focus automatically;</li>
 *   <li>{@link #focus(Focusable)}, {@link #focusNext()}, {@link #focusPrevious()} - move focus,
 *       wrapping around at both ends;</li>
 *   <li>{@link #dispatch(InputEvent)} - hand a key or paste to the focused member, with Tab and
 *       Shift+Tab as traversal when the member ignores them;</li>
 *   <li>{@link #focused()}, {@link #contains(Focusable)}, {@link #members()}, {@link #size()},
 *       {@link #isEmpty()} - queries.</li>
 * </ul>
 *
 * <h2>Invariants</h2>
 * <ul>
 *   <li>{@code focused().isPresent() == !isEmpty()}: a non-empty ring always has a focused
 *       member; there is no unfocused state.</li>
 *   <li>Membership is by identity; a component is a member at most once.</li>
 *   <li>Moving focus to the member that already has it runs no callback.</li>
 * </ul>
 *
 * <h2>Callback Order</h2>
 * <p>When focus moves from {@code a} to {@code b}, {@code a.onFocusLost()} runs first, while
 * {@code a} is still focused; then focus moves; then {@code b.onFocusGained()} runs, while
 * {@code b} is already focused. The commands of both callbacks are returned as one
 * {@link Cmd#batch(Cmd...)}. If a callback throws, the exception propagates: a throwing
 * {@code onFocusLost} leaves focus where it was, a throwing {@code onFocusGained} leaves the new
 * member focused. The focus callbacks must not change the ring; every mutator throws
 * {@link IllegalStateException} while one runs.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. A ring is confined to one thread at a time - in an application the event
 * loop thread, where its view runs. Other threads post a message instead of changing it. No
 * thread check is made; only the re-entrancy guard for focus callbacks is enforced.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * final class LoginView implements View {
 *     private final TextField user = new TextField();
 *     private final TextField password = new TextField();
 *     private final FocusRing focus = new FocusRing();
 *
 *     @Override
 *     public Cmd onEnter(ViewContext context) {
 *         return Cmd.batch(focus.add(user), focus.add(password));   // user gets focus
 *     }
 *
 *     @Override
 *     public DispatchResult handle(Msg msg) {
 *         if (msg instanceof Msg.Input(InputEvent event)) {
 *             return focus.dispatch(event);                          // Tab moves to password
 *         }
 *         return DispatchResult.ignored();
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         user.render(screen, 0, focus.focused().orElse(null) == user);
 *         password.render(screen, 1, focus.focused().orElse(null) == password);
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Focusable
 * @see View
 * @since 0.1.0
 */
public final class FocusRing {

    /**
     * The Tab key without modifiers: moves focus to the next member.
     */
    @NotNull
    private static final KeyEvent TAB = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.NONE);

    /**
     * Shift+Tab: moves focus to the previous member.
     */
    @NotNull
    private static final KeyEvent SHIFT_TAB =
            new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.SHIFT);

    /**
     * The members in traversal order.
     *
     * <p>A list rather than an identity set, because order is the point of a ring; membership is
     * tested by identity with {@link #indexOf(Focusable)}. Confined to the ring's thread.</p>
     */
    @NotNull
    private final List<Focusable> members = new ArrayList<>();

    /**
     * The index of the focused member in {@link #members}, or {@code -1} exactly when the ring is
     * empty.
     */
    private int focusedIndex = -1;

    /**
     * Whether a focus callback is running; mutators throw while it is set.
     *
     * <p>Set around each {@code onFocusGained}/{@code onFocusLost} call and cleared in a
     * {@code finally}, so a throwing callback does not leave the ring locked.</p>
     */
    private boolean notifying;

    /**
     * Creates an empty ring.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * FocusRing focus = new FocusRing();
     * focus.isEmpty();   // true
     * }</pre>
     */
    public FocusRing() {
    }

    /**
     * Appends a member.
     *
     * <p>If the ring was empty, the new member becomes focused and its
     * {@link Focusable#onFocusGained()} runs; its command is returned. Otherwise focus does not
     * change, no callback runs and {@link Cmd#none()} is returned.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onEnter(ViewContext context) {
     *     return Cmd.batch(focus.add(nameField), focus.add(emailField), focus.add(submitButton));
     * }
     * }</pre>
     *
     * @param member the component to add; must not be {@code null}
     * @return the command of {@code onFocusGained} if the member received focus, else
     *         {@link Cmd#none()}; never {@code null}
     * @throws NullPointerException     if {@code member} is {@code null}, or its
     *                                  {@code onFocusGained} returns {@code null}
     * @throws IllegalArgumentException if {@code member} is already a member
     * @throws IllegalStateException    if called from a focus callback of this ring
     */
    @CheckReturnValue
    @NotNull
    public Cmd add(@NotNull final Focusable member) {
        Objects.requireNonNull(member, "member");
        requireNotNotifying();
        if (indexOf(member) >= 0) {
            throw new IllegalArgumentException("already a member");
        }
        this.members.add(member);
        if (this.focusedIndex >= 0) {
            return Cmd.none();
        }
        this.focusedIndex = 0;
        return gained(member);
    }

    /**
     * Removes a member.
     *
     * <p>Removing a member that does not have focus runs no callback, and focus stays on the same
     * member. Removing the focused member runs its {@link Focusable#onFocusLost()} first, while it
     * is still a focused member; then it is removed; then, if members remain, focus goes to the
     * member that followed it - or to the first member if it was the last - and that member's
     * {@link Focusable#onFocusGained()} runs.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // members [a, b, c], c focused
     * Cmd cmd = focus.remove(c);   // c.onFocusLost(), then a.onFocusGained(); a is focused
     * }</pre>
     *
     * @param member the component to remove; must not be {@code null}
     * @return the batch of the focus callbacks' commands, or {@link Cmd#none()} if none ran or
     *         {@code member} was not a member; never {@code null}
     * @throws NullPointerException  if {@code member} is {@code null}, or a callback returns
     *                               {@code null}
     * @throws IllegalStateException if called from a focus callback of this ring
     */
    @CheckReturnValue
    @NotNull
    public Cmd remove(@NotNull final Focusable member) {
        Objects.requireNonNull(member, "member");
        requireNotNotifying();
        final int index = indexOf(member);
        if (index < 0) {
            return Cmd.none();
        }
        if (index != this.focusedIndex) {
            this.members.remove(index);
            if (index < this.focusedIndex) {
                this.focusedIndex--;
            }
            return Cmd.none();
        }
        final Cmd lost = lost(member);
        this.members.remove(index);
        if (this.members.isEmpty()) {
            this.focusedIndex = -1;
            return lost;
        }
        this.focusedIndex = index == this.members.size() ? 0 : index;
        final Cmd gained = gained(this.members.get(this.focusedIndex));
        return Cmd.batch(lost, gained);
    }

    /**
     * Moves focus to a member.
     *
     * <p>If {@code member} already has focus, nothing happens. Otherwise the old member's
     * {@link Focusable#onFocusLost()} runs while it is still focused, focus moves, and the new
     * member's {@link Focusable#onFocusGained()} runs while it is focused.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (email.isInvalid()) {
     *     return DispatchResult.consumed(focus.focus(email));
     * }
     * }</pre>
     *
     * @param member the member to focus; must not be {@code null}
     * @return the batch of both callbacks' commands, or {@link Cmd#none()} if focus did not
     *         move; never {@code null}
     * @throws NullPointerException     if {@code member} is {@code null}, or a callback returns
     *                                  {@code null}
     * @throws IllegalArgumentException if {@code member} is not a member; the message is
     *                                  {@code "not a member"}
     * @throws IllegalStateException    if called from a focus callback of this ring
     */
    @CheckReturnValue
    @NotNull
    public Cmd focus(@NotNull final Focusable member) {
        Objects.requireNonNull(member, "member");
        requireNotNotifying();
        final int index = indexOf(member);
        if (index < 0) {
            throw new IllegalArgumentException("not a member");
        }
        return moveTo(index);
    }

    /**
     * Moves focus to the next member, wrapping from the last to the first.
     *
     * <p>A ring with fewer than two members does nothing and runs no callback.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // members [a, b, c], c focused
     * Cmd cmd = focus.focusNext();   // a is focused
     * }</pre>
     *
     * @return the batch of both callbacks' commands, or {@link Cmd#none()} if focus did not
     *         move; never {@code null}
     * @throws NullPointerException  if a callback returns {@code null}
     * @throws IllegalStateException if called from a focus callback of this ring
     */
    @CheckReturnValue
    @NotNull
    public Cmd focusNext() {
        return step(1);
    }

    /**
     * Moves focus to the previous member, wrapping from the first to the last.
     *
     * <p>A ring with fewer than two members does nothing and runs no callback.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // members [a, b, c], a focused
     * Cmd cmd = focus.focusPrevious();   // c is focused
     * }</pre>
     *
     * @return the batch of both callbacks' commands, or {@link Cmd#none()} if focus did not
     *         move; never {@code null}
     * @throws NullPointerException  if a callback returns {@code null}
     * @throws IllegalStateException if called from a focus callback of this ring
     */
    @CheckReturnValue
    @NotNull
    public Cmd focusPrevious() {
        return step(-1);
    }

    /**
     * Returns the focused member.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * boolean nameFocused = focus.focused().orElse(null) == nameField;
     * }</pre>
     *
     * @return the focused member, or an empty optional exactly when the ring is empty; never
     *         {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<Focusable> focused() {
        return this.focusedIndex < 0 ? Optional.empty() : Optional.of(this.members.get(this.focusedIndex));
    }

    /**
     * Returns whether a component is a member, compared by identity.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (!focus.contains(errorButton)) {
     *     Cmd cmd = focus.add(errorButton);
     * }
     * }</pre>
     *
     * @param member the component; must not be {@code null}
     * @return {@code true} if this exact instance is a member
     * @throws NullPointerException if {@code member} is {@code null}
     */
    @Contract(pure = true)
    public boolean contains(@NotNull final Focusable member) {
        Objects.requireNonNull(member, "member");
        return indexOf(member) >= 0;
    }

    /**
     * Returns the members in traversal order.
     *
     * <p>The list is a snapshot: later changes to the ring do not affect it.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * for (Focusable member : focus.members()) {
     *     // lay out each member
     * }
     * }</pre>
     *
     * @return an unmodifiable snapshot of the members; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<Focusable> members() {
        return List.copyOf(this.members);
    }

    /**
     * Returns the number of members.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new FocusRing().size();   // 0
     * }</pre>
     *
     * @return the number of members
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int size() {
        return this.members.size();
    }

    /**
     * Returns whether the ring has no member.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new FocusRing().isEmpty();   // true
     * }</pre>
     *
     * @return {@code true} if the ring has no member, which is also exactly when nothing is
     *         focused
     */
    @Contract(pure = true)
    public boolean isEmpty() {
        return this.members.isEmpty();
    }

    /**
     * Hands an input event to the focused member.
     *
     * <ul>
     *   <li>A {@link KeyEvent} goes to the focused member's {@link Focusable#handleKey(KeyEvent)}.
     *       If the member consumes it, that result is returned. If the member ignores it, Tab
     *       (without modifiers) moves focus to the next member and Shift+Tab to the previous one,
     *       and the result is consumed with the traversal's command - also in a one-member ring,
     *       where focus stays put. Any other ignored key is returned as ignored.</li>
     *   <li>A {@link PasteEvent} goes to the focused member's
     *       {@link Focusable#handlePaste(PasteEvent)} and its result is returned.</li>
     *   <li>A {@link MouseEvent} or {@link ResizeEvent} is ignored; no member is called.</li>
     *   <li>An empty ring ignores everything.</li>
     * </ul>
     * <p>A member's handler may change the ring, for example move focus itself; traversal then
     * only happens if the handler returned {@link DispatchResult#ignored()}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public DispatchResult handle(Msg msg) {
     *     if (msg instanceof Msg.Input(InputEvent event)) {
     *         return focus.dispatch(event);
     *     }
     *     return DispatchResult.ignored();
     * }
     * }</pre>
     *
     * @param event the input event; must not be {@code null}
     * @return the member's result, a consumed traversal, or {@link DispatchResult#ignored()};
     *         never {@code null}
     * @throws NullPointerException  if {@code event} is {@code null}, or a member callback returns
     *                               {@code null} (the message names the callback, for example
     *                               {@code "handleKey returned null"})
     * @throws IllegalStateException if traversal is needed while a focus callback of this ring is
     *                               running
     */
    @CheckReturnValue
    @NotNull
    public DispatchResult dispatch(@NotNull final InputEvent event) {
        Objects.requireNonNull(event, "event");
        return switch (event) {
            case KeyEvent key -> dispatchKey(key);
            case PasteEvent paste -> this.focusedIndex < 0
                    ? DispatchResult.ignored()
                    : Objects.requireNonNull(this.members.get(this.focusedIndex).handlePaste(paste),
                            "handlePaste returned null");
            case MouseEvent mouse -> DispatchResult.ignored();
            case ResizeEvent resize -> DispatchResult.ignored();
        };
    }

    /**
     * Hands a key to the focused member and falls back to Tab traversal.
     *
     * <p>Separate from {@link #dispatch(InputEvent)} because the key path has the fallback logic;
     * the traversal uses the focus state after the handler returned, since the handler may have
     * changed the ring.</p>
     *
     * @param key the key event; must not be {@code null}
     * @return the member's result, a consumed traversal, or {@link DispatchResult#ignored()};
     *         never {@code null}
     * @throws NullPointerException if the member's {@code handleKey} returns {@code null}
     */
    @NotNull
    private DispatchResult dispatchKey(@NotNull final KeyEvent key) {
        if (this.focusedIndex < 0) {
            return DispatchResult.ignored();
        }
        final DispatchResult result = Objects.requireNonNull(this.members.get(this.focusedIndex).handleKey(key),
                "handleKey returned null");
        if (result.isConsumed()) {
            return result;
        }
        if (key.equals(TAB)) {
            return DispatchResult.consumed(focusNext());
        }
        if (key.equals(SHIFT_TAB)) {
            return DispatchResult.consumed(focusPrevious());
        }
        return DispatchResult.ignored();
    }

    /**
     * Moves focus by a signed number of positions, wrapping around.
     *
     * <p>Shared by {@link #focusNext()} and {@link #focusPrevious()}; a ring with fewer than two
     * members has nowhere to move, so it returns before any callback.</p>
     *
     * @param delta {@code 1} for the next member, {@code -1} for the previous one
     * @return the batch of both callbacks' commands, or {@link Cmd#none()}; never {@code null}
     * @throws IllegalStateException if a focus callback of this ring is running
     */
    @NotNull
    private Cmd step(final int delta) {
        requireNotNotifying();
        if (this.members.size() < 2) {
            return Cmd.none();
        }
        return moveTo(Math.floorMod(this.focusedIndex + delta, this.members.size()));
    }

    /**
     * Moves focus to the member at an index, running the callbacks in the documented order.
     *
     * <p>The single place where focus moves between two existing members, so the order lost,
     * move, gained holds for every public operation.</p>
     *
     * @param index the index of the member to focus; a valid index into {@link #members}
     * @return the batch of both callbacks' commands, or {@link Cmd#none()} if {@code index} is
     *         already focused; never {@code null}
     * @throws NullPointerException if a callback returns {@code null}
     */
    @NotNull
    private Cmd moveTo(final int index) {
        if (index == this.focusedIndex) {
            return Cmd.none();
        }
        final Cmd lost = lost(this.members.get(this.focusedIndex));
        this.focusedIndex = index;
        final Cmd gained = gained(this.members.get(index));
        return Cmd.batch(lost, gained);
    }

    /**
     * Runs a member's {@link Focusable#onFocusGained()} under the re-entrancy guard.
     *
     * @param member the member that gained focus; must not be {@code null}
     * @return the callback's command; never {@code null}
     * @throws NullPointerException if the callback returns {@code null}
     */
    @NotNull
    private Cmd gained(@NotNull final Focusable member) {
        this.notifying = true;
        try {
            return Objects.requireNonNull(member.onFocusGained(), "onFocusGained returned null");
        } finally {
            this.notifying = false;
        }
    }

    /**
     * Runs a member's {@link Focusable#onFocusLost()} under the re-entrancy guard.
     *
     * @param member the member losing focus; must not be {@code null}
     * @return the callback's command; never {@code null}
     * @throws NullPointerException if the callback returns {@code null}
     */
    @NotNull
    private Cmd lost(@NotNull final Focusable member) {
        this.notifying = true;
        try {
            return Objects.requireNonNull(member.onFocusLost(), "onFocusLost returned null");
        } finally {
            this.notifying = false;
        }
    }

    /**
     * Rejects a change of the ring from inside a focus callback.
     *
     * @throws IllegalStateException if a focus callback of this ring is running
     */
    private void requireNotNotifying() {
        if (this.notifying) {
            throw new IllegalStateException("the focus ring must not change while notifying a member");
        }
    }

    /**
     * Returns the index of a member, compared by identity.
     *
     * <p>Identity rather than {@code equals}, because components are usually mutable objects and
     * two equal records are still two components on the screen.</p>
     *
     * @param member the component to look for; must not be {@code null}
     * @return the index of this exact instance, or {@code -1} if it is not a member
     */
    @SuppressWarnings("ReferenceEquality")
    private int indexOf(@NotNull final Focusable member) {
        for (int index = 0; index < this.members.size(); index++) {
            if (this.members.get(index) == member) {
                return index;
            }
        }
        return -1;
    }
}
