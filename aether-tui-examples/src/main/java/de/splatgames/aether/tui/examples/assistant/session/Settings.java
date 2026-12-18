package de.splatgames.aether.tui.examples.assistant.session;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * The current choice of every {@link Setting}.
 *
 * <p>A new instance holds the defaults. The settings screen cycles a setting to its next choice, and
 * the views, the transcript layout and the runner read them whenever they need them, so a change
 * takes effect with the next frame or the next step.</p>
 *
 * <h2>Example</h2>
 * <pre>{@code
 * Settings settings = new Settings();
 * settings.cycle(Setting.SHOW_TIPS);
 * settings.isOn(Setting.SHOW_TIPS);          // false
 * settings.value(Setting.STREAMING_SPEED);   // "normal"
 * }</pre>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. Confined to the event loop thread, like the session that owns it.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class Settings {

    /** The index of the current choice of every setting. */
    @NotNull
    private final Map<Setting, Integer> choices = new EnumMap<>(Setting.class);

    /**
     * Creates settings with every setting at its default.
     */
    public Settings() {
        for (final Setting setting : Setting.values()) {
            this.choices.put(setting, setting.defaultChoice());
        }
    }

    /**
     * Returns the current choice of a setting.
     *
     * @param setting the setting; must not be {@code null}
     * @return one of {@link Setting#choices()}; never {@code null}
     * @throws NullPointerException if {@code setting} is {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public String value(@NotNull final Setting setting) {
        return setting.choices().get(index(setting));
    }

    /**
     * Returns whether a switch is on.
     *
     * @param setting the switch; must not be {@code null}
     * @return {@code true} if its current choice is {@code true}
     * @throws NullPointerException     if {@code setting} is {@code null}
     * @throws IllegalArgumentException if {@code setting} is not a switch
     */
    @Contract(pure = true)
    public boolean isOn(@NotNull final Setting setting) {
        if (!setting.isSwitch()) {
            throw new IllegalArgumentException(setting + " is not a switch");
        }
        return index(setting) == 0;
    }

    /**
     * Returns whether a setting is at its default choice.
     *
     * @param setting the setting; must not be {@code null}
     * @return {@code true} if the current choice is the default
     * @throws NullPointerException if {@code setting} is {@code null}
     */
    @Contract(pure = true)
    public boolean isDefault(@NotNull final Setting setting) {
        return index(setting) == setting.defaultChoice();
    }

    /**
     * Moves a setting to its next choice, after the last one back to the first.
     *
     * @param setting the setting; must not be {@code null}
     * @return the new choice; never {@code null}
     * @throws NullPointerException if {@code setting} is {@code null}
     */
    @NotNull
    public String cycle(@NotNull final Setting setting) {
        this.choices.put(setting, (index(setting) + 1) % setting.choices().size());
        return value(setting);
    }

    /**
     * Returns the index of the current choice of a setting.
     *
     * @param setting the setting; must not be {@code null}
     * @return the index into {@link Setting#choices()}
     * @throws NullPointerException if {@code setting} is {@code null}
     */
    @Contract(pure = true)
    private int index(@NotNull final Setting setting) {
        return this.choices.get(Objects.requireNonNull(setting, "setting"));
    }
}
