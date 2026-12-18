package de.splatgames.aether.tui.examples.assistant.ui;

import de.splatgames.aether.tui.render.Color;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

/**
 * The colors of the assistant, derived from the running theme where possible.
 *
 * <p>The theme supplies the base, accent, success and error colors, so the demo follows
 * {@code Theme.dark()} and {@code Theme.light()}. A few colors have no theme role - the warm
 * highlight of the spinner, the muted gray of secondary text, the diff backgrounds - and are fixed
 * true colors; terminals without true color map them to the nearest palette entry.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; safe to share.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class Palette {

    /** The warm highlight of the spinner, the welcome star and the permission dialog. */
    @NotNull
    public static final Color HIGHLIGHT = Color.rgb(215, 119, 87);

    /** The lighter tone of the highlight that sweeps across the status line's verb. */
    @NotNull
    public static final Color SHIMMER = Color.rgb(245, 185, 160);

    /** The color of the accept-edits mode in the footer. */
    @NotNull
    public static final Color ACCEPT_EDITS = Color.rgb(175, 135, 255);

    /** The color of plan mode in the footer. */
    @NotNull
    public static final Color PLAN_MODE = Color.rgb(72, 150, 140);

    /** The background of the user's prompts in the transcript. */
    @NotNull
    public static final Color PROMPT_BACKGROUND = Color.rgb(55, 55, 55);

    /** The gray of secondary text: hints, the prompt border, tool output. */
    @NotNull
    public static final Color MUTED = Color.rgb(136, 136, 136);

    /** The background of added lines in a diff. */
    @NotNull
    public static final Color DIFF_ADDED = Color.rgb(34, 92, 43);

    /** The background of removed lines in a diff. */
    @NotNull
    public static final Color DIFF_REMOVED = Color.rgb(122, 41, 54);

    /** The color of inline code and code blocks. */
    @NotNull
    public static final Color CODE = Color.rgb(177, 185, 249);

    /** The theme the other styles are derived from. */
    @NotNull
    private final Theme theme;

    /**
     * Creates a palette for a theme.
     *
     * @param theme the running theme; must not be {@code null}
     */
    public Palette(@NotNull final Theme theme) {
        this.theme = theme;
    }

    /**
     * Returns the style of ordinary text.
     *
     * @return the theme's base style; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Style base() {
        return this.theme.baseStyle();
    }

    /**
     * Returns the style of secondary text.
     *
     * @return the base style in {@link #MUTED}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Style muted() {
        return base().withForeground(MUTED);
    }

    /**
     * Returns the style of highlighted text.
     *
     * @return the base style in {@link #HIGHLIGHT}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Style highlight() {
        return base().withForeground(HIGHLIGHT);
    }

    /**
     * Returns the style of the theme's accent.
     *
     * @return the base style in the accent color; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Style accent() {
        return base().withForeground(this.theme.accent());
    }

    /**
     * Returns the style of successes.
     *
     * @return the base style in the success color; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Style success() {
        return base().withForeground(this.theme.success());
    }

    /**
     * Returns the style of failures.
     *
     * @return the base style in the error color; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Style error() {
        return base().withForeground(this.theme.error());
    }

    /**
     * Returns the style of code.
     *
     * @return the base style in {@link #CODE}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Style code() {
        return base().withForeground(CODE);
    }

    /**
     * Returns the style of the user's prompts in the transcript.
     *
     * @return the base style on {@link #PROMPT_BACKGROUND}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Style prompt() {
        return base().withBackground(PROMPT_BACKGROUND);
    }
}
