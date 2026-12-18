package de.splatgames.aether.tui.input;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * The modifier keys held while a key or mouse event happened: Shift, Alt, Control and Meta.
 *
 * <p>{@code Modifiers} is a plain value of four flags. Two instances are equal exactly when all
 * four flags are equal, so {@code new Modifiers(false, false, true, false)} equals
 * {@link #CONTROL}; compare with {@link #equals(Object)}, never with {@code ==}. Combinations are
 * built with {@link #plus(Modifiers)}.</p>
 *
 * <h2>What a Terminal Can Report</h2>
 * <ul>
 *   <li>{@link #shift()} - reported for special keys, function keys and mouse events. For a
 *       printable character it is never set: the terminal already delivers the shifted character
 *       ({@code A} rather than Shift+{@code a}).</li>
 *   <li>{@link #alt()} - reported when the terminal prefixes a key with ESC, as xterm-compatible
 *       terminals do for Alt, through the xterm modifier parameter, and for mouse events.</li>
 *   <li>{@link #control()} - reported for control characters (Ctrl+letter is always the
 *       lowercase letter), through the xterm modifier parameter, and for mouse events.</li>
 *   <li>{@link #meta()} - reported only through the xterm modifier parameters {@code 9..16}.
 *       Mouse reports carry no separate Meta flag; their Meta/Alt bit is reported as
 *       {@link #alt()}.</li>
 * </ul>
 *
 * <h2>Constants - Quick Reference</h2>
 * <ul>
 *   <li>{@link #NONE} - no modifier;</li>
 *   <li>{@link #SHIFT}, {@link #ALT}, {@link #CONTROL}, {@link #META} - exactly one
 *       modifier.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; freely shareable between threads.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * Modifiers ctrlShift = Modifiers.CONTROL.plus(Modifiers.SHIFT);
 * KeyEvent pressed = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.LEFT, ctrlShift);
 * if (pressed.modifiers().control() && pressed.modifiers().shift()) {
 *     System.out.println("select word to the left");
 * }
 * boolean plain = pressed.modifiers().isNone(); // false
 * }</pre>
 *
 * @param shift   whether Shift was held
 * @param alt     whether Alt was held
 * @param control whether Control was held
 * @param meta    whether Meta was held
 * @author Erik Pförtner
 * @see KeyEvent
 * @see MouseEvent
 * @since 0.1.0
 */
public record Modifiers(boolean shift, boolean alt, boolean control, boolean meta) {

    /**
     * No modifier held.
     */
    @NotNull
    public static final Modifiers NONE = new Modifiers(false, false, false, false);

    /**
     * Only Shift held.
     */
    @NotNull
    public static final Modifiers SHIFT = new Modifiers(true, false, false, false);

    /**
     * Only Alt held.
     */
    @NotNull
    public static final Modifiers ALT = new Modifiers(false, true, false, false);

    /**
     * Only Control held.
     */
    @NotNull
    public static final Modifiers CONTROL = new Modifiers(false, false, true, false);

    /**
     * Only Meta held.
     */
    @NotNull
    public static final Modifiers META = new Modifiers(false, false, false, true);

    /**
     * Returns the combination of these modifiers and {@code other}.
     *
     * <p>Each flag of the result is set when it is set in {@code this} or in {@code other}. The
     * result may be a new instance or one of the two operands; compare it with
     * {@link #equals(Object)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Modifiers both = Modifiers.SHIFT.plus(Modifiers.ALT);
     * // both equals new Modifiers(true, true, false, false)
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Allocates at most one record.</p>
     *
     * @param other the modifiers to add; must not be {@code null}
     * @return the component-wise OR of both; never {@code null}
     * @throws NullPointerException if {@code other} is {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Modifiers plus(@NotNull final Modifiers other) {
        Objects.requireNonNull(other, "other");
        return new Modifiers(
                this.shift || other.shift,
                this.alt || other.alt,
                this.control || other.control,
                this.meta || other.meta);
    }

    /**
     * Returns whether no modifier is held.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * boolean none = Modifiers.NONE.isNone();     // true
     * boolean shift = Modifiers.SHIFT.isNone();   // false
     * }</pre>
     *
     * @return {@code true} if all four flags are {@code false}, otherwise {@code false}
     */
    @Contract(pure = true)
    public boolean isNone() {
        return !this.shift && !this.alt && !this.control && !this.meta;
    }
}
