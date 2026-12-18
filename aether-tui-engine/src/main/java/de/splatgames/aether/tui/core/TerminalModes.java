package de.splatgames.aether.tui.core;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * The byte sequences that put a terminal into the event loop's session modes and back.
 *
 * <p>Wrong bytes here leave the user's terminal unusable after the application exits, so they are
 * kept in one place and tested byte for byte. Every method returns a fresh array, because a shared
 * array could be changed by any caller and would then corrupt every later session.</p>
 *
 * <p>All modes are DECSET ({@code CSI ? Pm h}) / DECRST ({@code CSI ? Pm l}) private modes from
 * the xterm control sequence reference, cross-checked against the {@code xterm-256color} terminfo
 * entry ({@code smcup}, {@code civis}, {@code BE}/{@code BD}, {@code XM}): 1049 alternate screen
 * with saved cursor, 2004 bracketed paste, 25 cursor visibility, 1000/1002/1003 the mouse tracking
 * protocols and 1006 SGR mouse encoding. The mouse protocols are mutually exclusive and emulators
 * differ in how enabling a second one affects the first, so every mouse change resets all three
 * before enabling one.</p>
 *
 * @author Erik Pförtner
 * @see EventLoop
 * @since 0.1.0
 */
final class TerminalModes {

    /** The Control Sequence Introducer, {@code ESC [}, that starts every sequence here. */
    @NotNull
    private static final String CSI = "\u001B[";

    /** DECSET 1049: switch to the alternate screen, saving the cursor. */
    @NotNull
    private static final String ALTERNATE_SCREEN_ON = CSI + "?1049h";

    /** DECRST 1049: return to the normal screen, restoring the cursor. */
    @NotNull
    private static final String ALTERNATE_SCREEN_OFF = CSI + "?1049l";

    /** DECSET 2004: send pasted text between bracket markers. */
    @NotNull
    private static final String BRACKETED_PASTE_ON = CSI + "?2004h";

    /** DECRST 2004: send pasted text unmarked. */
    @NotNull
    private static final String BRACKETED_PASTE_OFF = CSI + "?2004l";

    /** DECRST 25: hide the cursor. */
    @NotNull
    private static final String CURSOR_HIDE = CSI + "?25l";

    /** DECSET 25: show the cursor. */
    @NotNull
    private static final String CURSOR_SHOW = CSI + "?25h";

    /** SGR 0: reset every text attribute, so no color of the session leaks into the shell. */
    @NotNull
    private static final String SGR_RESET = CSI + "0m";

    /** DECSET 1000: report button presses and releases. */
    @NotNull
    private static final String MOUSE_BUTTONS_ON = CSI + "?1000h";

    /** DECRST 1000: stop reporting button presses and releases. */
    @NotNull
    private static final String MOUSE_BUTTONS_OFF = CSI + "?1000l";

    /** DECSET 1002: report buttons and motion while a button is held. */
    @NotNull
    private static final String MOUSE_DRAG_ON = CSI + "?1002h";

    /** DECRST 1002: stop reporting motion while a button is held. */
    @NotNull
    private static final String MOUSE_DRAG_OFF = CSI + "?1002l";

    /** DECSET 1003: report buttons and all motion. */
    @NotNull
    private static final String MOUSE_ALL_MOTION_ON = CSI + "?1003h";

    /** DECRST 1003: stop reporting all motion. */
    @NotNull
    private static final String MOUSE_ALL_MOTION_OFF = CSI + "?1003l";

    /** DECSET 1006: encode mouse reports as SGR sequences, which carry coordinates as decimal numbers. */
    @NotNull
    private static final String MOUSE_SGR_ON = CSI + "?1006h";

    /** DECRST 1006: stop encoding mouse reports as SGR sequences. */
    @NotNull
    private static final String MOUSE_SGR_OFF = CSI + "?1006l";

    /** Resets all three mouse tracking protocols, most inclusive first. */
    @NotNull
    private static final String MOUSE_PROTOCOLS_OFF =
            MOUSE_ALL_MOTION_OFF + MOUSE_DRAG_OFF + MOUSE_BUTTONS_OFF;

    /** Not instantiable; the class only holds sequences. */
    private TerminalModes() {
    }

    /**
     * Returns the sequence that enters the session modes: alternate screen, bracketed paste,
     * hidden cursor.
     *
     * <p>Mouse reporting is not part of it; the event loop switches it with
     * {@link #mouse(MouseMode)} when the program asks.</p>
     *
     * @return a new array with the ASCII bytes of the sequence; never {@code null}
     */
    @Contract(value = "-> new", pure = true)
    @NotNull
    static byte[] enterSession() {
        return ascii(ALTERNATE_SCREEN_ON + BRACKETED_PASTE_ON + CURSOR_HIDE);
    }

    /**
     * Undoes every mode a session may have set. Mouse reporting is always reset because a shutdown
     * hook cannot know which mode was active.
     *
     * @return a new array with the ASCII bytes of the sequence; never {@code null}
     */
    @Contract(value = "-> new", pure = true)
    @NotNull
    static byte[] leaveSession() {
        return ascii(mouseSequence(MouseMode.OFF)
                + BRACKETED_PASTE_OFF + SGR_RESET + ALTERNATE_SCREEN_OFF + CURSOR_SHOW);
    }

    /**
     * Returns the sequence that switches mouse reporting to a mode.
     *
     * <p>Every tracking protocol is reset first, so the result does not depend on the mode the
     * terminal was in.</p>
     *
     * @param mode the mouse mode to switch to; must not be {@code null}
     * @return a new array with the ASCII bytes of the sequence; never {@code null}
     * @throws NullPointerException if {@code mode} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static byte[] mouse(@NotNull final MouseMode mode) {
        Objects.requireNonNull(mode, "mode");
        return ascii(mouseSequence(mode));
    }

    /**
     * Returns the text of the sequence that switches mouse reporting to a mode.
     *
     * <p>Shared by {@link #mouse(MouseMode)} and {@link #leaveSession()}, so that leaving a session
     * resets mouse reporting exactly as switching it off does. SGR encoding is enabled together
     * with each tracking protocol and disabled when reporting is switched off.</p>
     *
     * @param mode the mouse mode to switch to; must not be {@code null}
     * @return the sequence; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static String mouseSequence(@NotNull final MouseMode mode) {
        return switch (mode) {
            case OFF -> MOUSE_PROTOCOLS_OFF + MOUSE_SGR_OFF;
            case BUTTONS -> MOUSE_PROTOCOLS_OFF + MOUSE_BUTTONS_ON + MOUSE_SGR_ON;
            case DRAG -> MOUSE_PROTOCOLS_OFF + MOUSE_DRAG_ON + MOUSE_SGR_ON;
            case ALL_MOTION -> MOUSE_PROTOCOLS_OFF + MOUSE_ALL_MOTION_ON + MOUSE_SGR_ON;
        };
    }

    /**
     * Encodes a sequence as bytes; every character of the sequences here is ASCII.
     *
     * @param sequence the sequence to encode; must not be {@code null}
     * @return a new array with one byte per character; never {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    private static byte[] ascii(@NotNull final String sequence) {
        return sequence.getBytes(StandardCharsets.US_ASCII);
    }
}
