package de.splatgames.aether.tui.core;

/**
 * Which mouse actions the terminal reports while the event loop runs.
 *
 * <p>Mouse reporting is off when a session starts. A program switches it with
 * {@link Cmd#mouseMode(MouseMode)}; the event loop writes the change to the terminal immediately
 * and reports the actions as {@link Msg.Input} of a
 * {@link de.splatgames.aether.tui.input.MouseEvent}. When the session ends, reporting is switched
 * off again, whatever mode was active.</p>
 *
 * <h2>Modes - Quick Reference</h2>
 * <ul>
 *   <li>{@link #OFF} - no reports; the terminal handles the mouse itself (text selection,
 *       scrolling its own history);</li>
 *   <li>{@link #BUTTONS} - button presses, releases and the wheel;</li>
 *   <li>{@link #DRAG} - additionally motion while a button is held;</li>
 *   <li>{@link #ALL_MOTION} - additionally every motion, which hover effects need.</li>
 * </ul>
 * <p>Each mode other than {@code OFF} uses SGR coordinate encoding, which has no coordinate
 * limit and is the encoding {@link de.splatgames.aether.tui.input.InputDecoder} understands. While
 * reporting is on, most terminals only select text when Shift is held.</p>
 *
 * <h2>Performance Notes</h2>
 * <p>{@link #ALL_MOTION} produces a message for every cell the pointer crosses. Request it only
 * while something on screen reacts to hovering.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Enum constants are immutable.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * @Override
 * public Cmd update(Msg msg) {
 *     if (msg instanceof Msg.Input(KeyEvent.CharKey(int codePoint, Modifiers modifiers))
 *             && codePoint == 'm') {
 *         hover = !hover;
 *         return Cmd.mouseMode(hover ? MouseMode.ALL_MOTION : MouseMode.BUTTONS);
 *     }
 *     return Cmd.none();
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Cmd#mouseMode(MouseMode)
 * @see de.splatgames.aether.tui.input.MouseEvent
 * @since 0.1.0
 */
public enum MouseMode {

    /**
     * No mouse reports.
     */
    OFF,

    /**
     * Button presses and releases, and wheel scrolling.
     */
    BUTTONS,

    /**
     * Everything {@link #BUTTONS} reports, plus pointer motion while a button is held.
     */
    DRAG,

    /**
     * Everything {@link #DRAG} reports, plus every pointer motion without a button.
     */
    ALL_MOTION
}
