package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * One keyboard shortcut: the key that triggers it, a description for help output, and the action
 * it stands for.
 *
 * <p>A binding matches a key event by {@code equals}. That is unambiguous because key events are
 * canonical: every key has exactly one representation. It also means some triggers can never
 * match, and those are rejected when the binding is created:</p>
 * <ul>
 *   <li>a {@link KeyEvent.CharKey} with Shift - a printable key never carries Shift; the shifted
 *       character itself arrives ({@code 'S'}, not {@code 's'} with Shift);</li>
 *   <li>a {@link KeyEvent.CharKey} of an uppercase letter {@code 'A'..'Z'} with Control - Ctrl
 *       plus a letter is always reported as the lowercase letter with Control.</li>
 * </ul>
 * <p>Alt is not affected: {@code CharKey('S', ALT)} is Alt+Shift+S and can be bound.</p>
 *
 * <h2>The Action Type</h2>
 * <p>The action is generic so that one binding type serves both styles of view. A view that
 * mutates its own state binds a {@code Supplier<Cmd>} and runs it with
 * {@link Keymap#dispatch(Keymap, KeyEvent)}; a view that turns input into messages binds an
 * application {@link de.splatgames.aether.tui.core.Msg} and looks it up with
 * {@link Keymap#actionFor(KeyEvent)}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable if the action is immutable.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * KeyBinding<Supplier<Cmd>> save = new KeyBinding<>(
 *         new KeyEvent.CharKey('s', Modifiers.CONTROL), "save", () -> {
 *             dirty = false;
 *             return Cmd.run(() -> store.write(document), Saved::new, SaveFailed::new);
 *         });
 *
 * Keymap<Supplier<Cmd>> keymap = new Keymap<Supplier<Cmd>>().bind(save);
 *
 * String help = keymap.bindings().stream()
 *         .map(binding -> binding.trigger() + " " + binding.description())
 *         .collect(Collectors.joining("   "));
 * }</pre>
 *
 * @param trigger     the key that triggers the binding; must not be {@code null} and must be a key
 *                    the terminal can report
 * @param description a short text for help output; must not be {@code null}, may be empty for a
 *                    binding not meant to be listed; kept as given
 * @param action      what the binding stands for; must not be {@code null}
 * @param <A>         the action type, for example {@code Supplier<Cmd>} or an application message
 * @author Erik Pförtner
 * @see Keymap
 * @since 0.1.0
 */
public record KeyBinding<A>(@NotNull KeyEvent trigger, @NotNull String description, @NotNull A action) {

    /**
     * Validates the components.
     *
     * <p>The components are checked for {@code null} in the order {@code trigger},
     * {@code description}, {@code action}; the trigger is checked for reachability afterwards.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * KeyBinding<String> help = new KeyBinding<>(new KeyEvent.FunctionKey(1, Modifiers.NONE), "help", "open-help");
     * // new KeyBinding<>(new KeyEvent.CharKey('S', Modifiers.CONTROL), "save", "save")
     * //     throws IllegalArgumentException - bind CharKey('s', CONTROL) instead
     * }</pre>
     *
     * @param trigger     the key that triggers the binding; must not be {@code null}
     * @param description a short text for help output; must not be {@code null}
     * @param action      what the binding stands for; must not be {@code null}
     * @throws NullPointerException     if a component is {@code null}; the message names it
     * @throws IllegalArgumentException if {@code trigger} is a {@link KeyEvent.CharKey} with Shift,
     *                                  or a {@link KeyEvent.CharKey} of {@code 'A'..'Z'} with
     *                                  Control; the message contains the trigger
     */
    public KeyBinding {
        Objects.requireNonNull(trigger, "trigger");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(action, "action");
        if (trigger instanceof KeyEvent.CharKey(int codePoint, Modifiers modifiers)) {
            if (modifiers.shift()) {
                throw new IllegalArgumentException(
                        "a printable key never carries Shift; bind the shifted character instead: " + trigger);
            }
            if (modifiers.control() && codePoint >= 'A' && codePoint <= 'Z') {
                throw new IllegalArgumentException("Ctrl+letter is reported as the lowercase letter: " + trigger);
            }
        }
    }
}
