package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.input.KeyEvent;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The keyboard shortcuts of one view: an ordered set of {@link KeyBinding}s, at most one per
 * key.
 *
 * <p>A keymap belongs to a view and is consulted in that view's {@link View#handle} before the
 * key reaches the focused component, so a shortcut works whichever component has focus. It is
 * separate from any command registry: a keymap maps keys, not typed command lines.</p>
 *
 * <h2>Operations</h2>
 * <ul>
 *   <li>{@link #bind(KeyEvent, String, Object)}, {@link #bind(KeyBinding)} - add a binding; a key
 *       that is already bound is rejected;</li>
 *   <li>{@link #unbind(KeyEvent)} - remove a binding, the way to change one;</li>
 *   <li>{@link #find(KeyEvent)}, {@link #actionFor(KeyEvent)} - look up the binding or action of
 *       a key by exact equality;</li>
 *   <li>{@link #bindings()} - all bindings in bind order, for help lines;</li>
 *   <li>{@link #dispatch(Keymap, KeyEvent)} - run the {@code Supplier<Cmd>} bound to a key and
 *       answer with a {@link DispatchResult}.</li>
 * </ul>
 *
 * <h2>Matching</h2>
 * <p>Lookup is exact: Ctrl+S ({@code CharKey('s', CONTROL)}) does not match a plain
 * {@code 's'}, and Shift+Tab does not match Tab. Key events are canonical, so each key has one
 * representation and equality is the right test.</p>
 *
 * <h2>Performance Notes</h2>
 * <p>Lookups are hash lookups; {@link #bindings()} copies the bindings.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. A keymap is confined to one thread at a time - in an application the event
 * loop thread, where its view runs. Other threads post a message instead of changing it.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * final class EditorView implements View {
 *     private final Keymap<Supplier<Cmd>> keymap = new Keymap<Supplier<Cmd>>()
 *             .bind(new KeyEvent.CharKey('s', Modifiers.CONTROL), "save", this::save)
 *             .bind(new KeyEvent.CharKey('c', Modifiers.CONTROL), "quit", Cmd::quit);
 *     private final FocusRing focus = new FocusRing();
 *
 *     @Override
 *     public DispatchResult handle(Msg msg) {
 *         if (msg instanceof Msg.Input(KeyEvent key)) {
 *             DispatchResult shortcut = Keymap.dispatch(keymap, key);
 *             if (shortcut.isConsumed()) {
 *                 return shortcut;
 *             }
 *         }
 *         if (msg instanceof Msg.Input(InputEvent event)) {
 *             return focus.dispatch(event);
 *         }
 *         return DispatchResult.ignored();
 *     }
 *
 *     private Cmd save() {
 *         return Cmd.run(() -> store.write(text()), Saved::new, SaveFailed::new);
 *     }
 *     // render(...) omitted
 * }
 * }</pre>
 *
 * @param <A> the action type, for example {@code Supplier<Cmd>} or an application message
 * @author Erik Pförtner
 * @see KeyBinding
 * @see View#handle(de.splatgames.aether.tui.core.Msg)
 * @since 0.1.0
 */
public final class Keymap<A> {

    /**
     * The bindings keyed by trigger, in bind order.
     *
     * <p>A linked map keeps the order for {@link #bindings()} while lookups stay hash lookups;
     * key events are records with value equality, so they are valid keys. Confined to the thread
     * that uses the keymap.</p>
     */
    @NotNull
    private final Map<KeyEvent, KeyBinding<A>> bindings = new LinkedHashMap<>();

    /**
     * Creates an empty keymap.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Keymap<Supplier<Cmd>> keymap = new Keymap<>();
     * }</pre>
     */
    public Keymap() {
    }

    /**
     * Adds a binding made of a trigger, a description and an action.
     *
     * <p>Equivalent to {@code bind(new KeyBinding<>(trigger, description, action))}, so the same
     * validation applies.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Keymap<Supplier<Cmd>> keymap = new Keymap<Supplier<Cmd>>()
     *         .bind(new KeyEvent.CharKey('o', Modifiers.CONTROL), "open", () -> openDialog())
     *         .bind(new KeyEvent.FunctionKey(1, Modifiers.NONE), "help", () -> showHelp());
     * }</pre>
     *
     * @param trigger     the key that triggers the binding; must not be {@code null}
     * @param description a short text for help output; must not be {@code null}, may be empty
     * @param action      what the binding stands for; must not be {@code null}
     * @return this keymap; never {@code null}
     * @throws NullPointerException     if an argument is {@code null}; the message names it
     * @throws IllegalArgumentException if the trigger can never be reported (see
     *                                  {@link KeyBinding}) or is already bound; the keymap is
     *                                  unchanged
     */
    @Contract("_, _, _ -> this")
    @NotNull
    public Keymap<A> bind(@NotNull final KeyEvent trigger, @NotNull final String description,
                          @NotNull final A action) {
        return bind(new KeyBinding<>(trigger, description, action));
    }

    /**
     * Adds a binding.
     *
     * <p>The binding is appended to the end of {@link #bindings()}. A binding whose action type is
     * a subtype of {@code A} is accepted and stored as a {@code KeyBinding<A>} with the same
     * components. A key that is already bound is rejected rather than silently replaced; to change
     * a binding, {@link #unbind(KeyEvent)} it first.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * KeyBinding<Supplier<Cmd>> quit =
     *         new KeyBinding<>(new KeyEvent.CharKey('c', Modifiers.CONTROL), "quit", Cmd::quit);
     * keymap.bind(quit);
     * }</pre>
     *
     * @param binding the binding to add; must not be {@code null}
     * @return this keymap; never {@code null}
     * @throws NullPointerException     if {@code binding} is {@code null}
     * @throws IllegalArgumentException if the binding's trigger is already bound; the message is
     *                                  {@code "already bound: "} followed by the trigger, and the
     *                                  keymap is unchanged
     */
    @Contract("_ -> this")
    @NotNull
    public Keymap<A> bind(@NotNull final KeyBinding<? extends A> binding) {
        Objects.requireNonNull(binding, "binding");
        if (this.bindings.containsKey(binding.trigger())) {
            throw new IllegalArgumentException("already bound: " + binding.trigger());
        }
        // Re-creating the binding gives it the exact type KeyBinding<A> without an unchecked cast.
        this.bindings.put(binding.trigger(), new KeyBinding<A>(binding.trigger(), binding.description(),
                binding.action()));
        return this;
    }

    /**
     * Removes the binding of a key.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * keymap.unbind(new KeyEvent.CharKey('s', Modifiers.CONTROL));
     * keymap.bind(new KeyEvent.CharKey('s', Modifiers.CONTROL), "save as", this::saveAs);
     * }</pre>
     *
     * @param trigger the key whose binding to remove; must not be {@code null}
     * @return {@code true} if a binding was removed, {@code false} if the key was not bound
     * @throws NullPointerException if {@code trigger} is {@code null}
     */
    public boolean unbind(@NotNull final KeyEvent trigger) {
        Objects.requireNonNull(trigger, "trigger");
        return this.bindings.remove(trigger) != null;
    }

    /**
     * Returns the binding of a key.
     *
     * <p>The key must equal the trigger exactly, modifiers included.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Optional<KeyBinding<Supplier<Cmd>>> binding = keymap.find(key);
     * binding.ifPresent(found -> status = "pressed " + found.description());
     * }</pre>
     *
     * @param key the pressed key; must not be {@code null}
     * @return the binding whose trigger equals {@code key}, or an empty optional; never
     *         {@code null}
     * @throws NullPointerException if {@code key} is {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<KeyBinding<A>> find(@NotNull final KeyEvent key) {
        Objects.requireNonNull(key, "key");
        return Optional.ofNullable(this.bindings.get(key));
    }

    /**
     * Returns the action bound to a key.
     *
     * <p>The lookup a view uses when its actions are messages: the message is handled by the
     * view's own update logic instead of being run.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Keymap<EditorMsg> keymap = new Keymap<EditorMsg>()
     *         .bind(new KeyEvent.CharKey('s', Modifiers.CONTROL), "save", new EditorMsg.Save());
     * Optional<EditorMsg> message = keymap.actionFor(key);
     * }</pre>
     *
     * @param key the pressed key; must not be {@code null}
     * @return the action of the binding whose trigger equals {@code key}, or an empty optional;
     *         never {@code null}
     * @throws NullPointerException if {@code key} is {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<A> actionFor(@NotNull final KeyEvent key) {
        return find(key).map(KeyBinding::action);
    }

    /**
     * Returns all bindings in the order they were bound.
     *
     * <p>A binding that was unbound and bound again is at the end. The list is a snapshot: later
     * changes to the keymap do not affect it.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * StringBuilder help = new StringBuilder();
     * for (KeyBinding<Supplier<Cmd>> binding : keymap.bindings()) {
     *     if (!binding.description().isEmpty()) {
     *         help.append(binding.trigger()).append(' ').append(binding.description()).append("   ");
     *     }
     * }
     * }</pre>
     *
     * @return an unmodifiable snapshot of the bindings; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<KeyBinding<A>> bindings() {
        return List.copyOf(this.bindings.values());
    }

    /**
     * Returns the number of bindings.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new Keymap<Supplier<Cmd>>().size();   // 0
     * }</pre>
     *
     * @return the number of bound keys
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int size() {
        return this.bindings.size();
    }

    /**
     * Returns whether the keymap has no binding.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new Keymap<Supplier<Cmd>>().isEmpty();   // true
     * }</pre>
     *
     * @return {@code true} if no key is bound
     */
    @Contract(pure = true)
    public boolean isEmpty() {
        return this.bindings.isEmpty();
    }

    /**
     * Runs the action bound to a key and answers with its command.
     *
     * <p>If {@code key} is not bound, nothing is run and the result is
     * {@link DispatchResult#ignored()}. Otherwise the bound supplier is called exactly once and
     * its command is returned as {@link DispatchResult#consumed(Cmd)}. Exceptions thrown by the
     * supplier propagate.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (msg instanceof Msg.Input(KeyEvent key)) {
     *     DispatchResult shortcut = Keymap.dispatch(keymap, key);
     *     if (shortcut.isConsumed()) {
     *         return shortcut;
     *     }
     * }
     * }</pre>
     *
     * @param keymap the keymap whose actions produce commands; must not be {@code null}
     * @param key    the pressed key; must not be {@code null}
     * @return {@link DispatchResult#ignored()} if {@code key} is unbound, else a
     *         {@link DispatchResult.Consumed} carrying the action's command; never {@code null}
     * @throws NullPointerException if {@code keymap} or {@code key} is {@code null} (the message
     *                              names it), or if the action returns {@code null} (message
     *                              {@code "action returned null"})
     */
    @NotNull
    public static DispatchResult dispatch(@NotNull final Keymap<? extends Supplier<? extends Cmd>> keymap,
                                          @NotNull final KeyEvent key) {
        Objects.requireNonNull(keymap, "keymap");
        Objects.requireNonNull(key, "key");
        final Optional<? extends Supplier<? extends Cmd>> action = keymap.actionFor(key);
        if (action.isEmpty()) {
            return DispatchResult.ignored();
        }
        final Cmd command = Objects.requireNonNull(action.get().get(), "action returned null");
        return DispatchResult.consumed(command);
    }
}
