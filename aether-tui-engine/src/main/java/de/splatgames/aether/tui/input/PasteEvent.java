package de.splatgames.aether.tui.input;

import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * Text the terminal delivered as one bracketed paste.
 *
 * <p>When bracketed paste mode is on, a terminal wraps pasted text in the markers
 * {@code ESC [ 200 ~} and {@code ESC [ 201 ~}. {@link InputDecoder} collects everything between
 * them into a single {@code PasteEvent} instead of decoding it as key presses, so a pasted
 * newline does not submit a form and a pasted escape sequence does not move the cursor.</p>
 *
 * <h2>Content</h2>
 * <ul>
 *   <li>The text is exactly the pasted bytes decoded as UTF-8; malformed bytes become
 *       {@code U+FFFD}.</li>
 *   <li>Control characters are kept as they arrived: CR, LF, TAB and ESC included. Newlines are
 *       not normalized; a text widget that stores lines converts {@code "\r\n"} and {@code "\r"}
 *       itself.</li>
 *   <li>The text may be empty.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; freely shareable between threads.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * static void onPaste(PasteEvent paste, StringBuilder field) {
 *     String singleLine = paste.text().replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ');
 *     field.append(singleLine);
 * }
 * }</pre>
 *
 * @param text the pasted text; must not be {@code null}, may be empty
 * @author Erik Pförtner
 * @see InputDecoder
 * @since 0.1.0
 */
public record PasteEvent(@NotNull String text) implements InputEvent {

    /**
     * Validates the text.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * PasteEvent paste = new PasteEvent("line one\rline two");
     * }</pre>
     *
     * @param text the pasted text; must not be {@code null}, may be empty
     * @throws NullPointerException if {@code text} is {@code null}
     */
    public PasteEvent {
        Objects.requireNonNull(text, "text");
    }
}
