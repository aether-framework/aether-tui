package de.splatgames.aether.tui.examples.assistant.ui;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;

/**
 * The animated ghost of the welcome banner.
 *
 * <p>The ghost is three rows of half blocks, eight columns wide. Its animation is a loop of
 * {@link #LOOP_FRAMES} frames: the hem waves every second frame, and the eyes look ahead, blink, look
 * left, look right, look ahead again and blink once more. Every frame has the same width, so the text
 * beside the ghost never moves.</p>
 *
 * <pre>
 * ▄▄████▄▄
 * ██ ██ ██
 * █▀█▀▀█▀█
 * </pre>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; safe to call from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class Mascot {

    /** How many frames one loop of the animation has. */
    public static final int LOOP_FRAMES = 40;

    /** The head, the same in every frame. */
    @NotNull
    private static final String HEAD = "▄▄████▄▄";

    /** The eyes looking ahead. */
    @NotNull
    private static final String EYES_AHEAD = "██ ██ ██";

    /** The eyes looking left. */
    @NotNull
    private static final String EYES_LEFT = "█ ██ ███";

    /** The eyes looking right. */
    @NotNull
    private static final String EYES_RIGHT = "███ ██ █";

    /** The eyes half closed, in the middle of a blink. */
    @NotNull
    private static final String EYES_BLINK = "██▀██▀██";

    /** The hem in its first position. */
    @NotNull
    private static final String HEM_LEFT = "█▀█▀▀█▀█";

    /** The hem in its second position. */
    @NotNull
    private static final String HEM_RIGHT = "▀█▀██▀█▀";

    /**
     * Prevents instantiation: this class only holds the frames.
     */
    private Mascot() {
    }

    /**
     * Returns one frame of the animation.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * List<String> rows = Mascot.frame(tick); // three rows of eight columns
     * }</pre>
     *
     * @param frame the frame number; any value, taken modulo {@link #LOOP_FRAMES}
     * @return the three rows of the frame, top first; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public static List<String> frame(final long frame) {
        final int step = (int) Math.floorMod(frame, LOOP_FRAMES);
        final String eyes;
        if (step == 14 || step == 36) {
            eyes = EYES_BLINK;
        } else if (step >= 20 && step < 26) {
            eyes = EYES_LEFT;
        } else if (step >= 26 && step < 32) {
            eyes = EYES_RIGHT;
        } else {
            eyes = EYES_AHEAD;
        }
        return List.of(HEAD, eyes, step / 2 % 2 == 0 ? HEM_LEFT : HEM_RIGHT);
    }
}
