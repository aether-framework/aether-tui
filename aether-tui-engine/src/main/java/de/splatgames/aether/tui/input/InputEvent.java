package de.splatgames.aether.tui.input;

/**
 * Something the user did at the terminal: a key press, a mouse action, a paste or a change of the
 * window size.
 *
 * <p>{@code InputEvent} is the common result type of {@link InputDecoder}, which turns the raw
 * bytes a terminal delivers into these values. It is a closed hierarchy of exactly four kinds, so
 * code that reacts to input consumes it with an exhaustive {@code switch} without a
 * {@code default} branch: a new kind of event is a compile error at every place that must handle
 * it, not a silently ignored case.</p>
 *
 * <h2>Event Kinds</h2>
 * <ul>
 *   <li>{@link KeyEvent} - a key press, itself closed over {@link KeyEvent.CharKey} (a
 *       character), {@link KeyEvent.SpecialKey} (Enter, arrows, Delete, ...) and
 *       {@link KeyEvent.FunctionKey} (F1, F2, ...), each with its {@link Modifiers}.</li>
 *   <li>{@link MouseEvent} - a button press or release, a drag, a movement without a button, or
 *       a wheel step, at a zero-based cell position.</li>
 *   <li>{@link PasteEvent} - text the terminal delivered as one bracketed paste, not decoded as
 *       keys.</li>
 *   <li>{@link ResizeEvent} - the terminal window has a new size. The decoder never produces it;
 *       it comes from whatever polls the terminal size.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Every implementation is an immutable record. Events may be handed between threads and shared
 * freely.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * InputDecoder decoder = new InputDecoder();
 * byte[] bytes = {0x1B, '[', 'A', 'q'};
 * for (InputEvent event : decoder.feed(bytes, 0, bytes.length)) {
 *     String description = switch (event) {
 *         case KeyEvent.CharKey(int codePoint, Modifiers modifiers) ->
 *                 "character " + Character.toString(codePoint) + " " + modifiers;
 *         case KeyEvent.SpecialKey(KeyEvent.SpecialKeyType type, Modifiers modifiers) ->
 *                 "special key " + type + " " + modifiers;
 *         case KeyEvent.FunctionKey(int number, Modifiers modifiers) ->
 *                 "F" + number + " " + modifiers;
 *         case MouseEvent mouse -> mouse.action() + " at " + mouse.x() + "," + mouse.y();
 *         case PasteEvent(String text) -> "pasted " + text.length() + " characters";
 *         case ResizeEvent(int columns, int rows) -> "resized to " + columns + "x" + rows;
 *     };
 *     System.out.println(description);
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see InputDecoder
 * @since 0.1.0
 */
public sealed interface InputEvent permits KeyEvent, MouseEvent, PasteEvent, ResizeEvent {
}
