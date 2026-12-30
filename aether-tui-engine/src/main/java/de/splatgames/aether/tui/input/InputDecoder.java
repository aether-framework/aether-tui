package de.splatgames.aether.tui.input;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * Turns the raw bytes a terminal delivers in raw mode into {@link InputEvent}s.
 *
 * <p>A terminal sends a key press as one byte, as a UTF-8 sequence or as an escape sequence, a
 * mouse action as an SGR report and a paste as bracketed text, and a read from the terminal may
 * end in the middle of any of them. {@code InputDecoder} is a state machine that accumulates bytes
 * across any number of {@link #feed(byte[], int, int)} calls and returns every event as soon as
 * its last byte has arrived. It understands the xterm-compatible encodings that modern terminals
 * share; no terminfo database is consulted.</p>
 *
 * <h2>What Is Decoded</h2>
 * <ul>
 *   <li>Printable characters, ASCII or UTF-8, as {@link KeyEvent.CharKey}. Malformed UTF-8
 *       becomes {@code U+FFFD}, following the WHATWG decoder (one replacement per maximal
 *       invalid subsequence).</li>
 *   <li>C0 control bytes as Enter, Tab, Backspace and Ctrl+letter, as listed in
 *       {@link KeyEvent}.</li>
 *   <li>Alt+key, sent by the terminal as ESC followed by the key, as the key with
 *       {@link Modifiers#alt()}.</li>
 *   <li>Cursor keys, Home, End, Insert, Delete, Page Up, Page Down, back-tab and F1-F20 in their
 *       {@code CSI} and {@code SS3} forms, with the xterm modifier parameter (Shift, Alt,
 *       Control, Meta), and F1-F5 in the form {@code ESC [ [ A} to {@code ESC [ [ E} of the Linux
 *       text console.</li>
 *   <li>SGR mouse reports ({@code CSI < Cb ; Cx ; Cy M} / {@code m}) as {@link MouseEvent}.</li>
 *   <li>Bracketed paste ({@code CSI 200 ~} ... {@code CSI 201 ~}) as one {@link PasteEvent}; its
 *       content is never decoded as keys. A paste of more than 1 MiB arrives as several
 *       consecutive {@code PasteEvent}s, each split at a character boundary. The first
 *       {@code CSI 201 ~} ends the paste: the content is only kept apart from key presses as long
 *       as the terminal removes that end marker from the text it pastes, as terminals with
 *       bracketed paste support are expected to do.</li>
 * </ul>
 * <p>Sequences the decoder does not support (focus reports, the kitty keyboard protocol,
 * modifyOtherKeys, other mouse encodings, unknown final bytes) are dropped silently. Any other
 * byte content is accepted too: no input makes the decoder throw.</p>
 *
 * <h2>The Escape Timeout</h2>
 * <p>ESC is both the Escape key and the first byte of every escape sequence, and nothing in the
 * byte stream says which one it is. The decoder therefore waits: a started sequence that does not
 * continue within {@link #escapeTimeout()} is resolved as keys. A lone ESC becomes Escape,
 * {@code ESC [} becomes Alt+{@code [}, {@code ESC O} becomes Alt+{@code O}, {@code ESC [ [}
 * becomes Alt+{@code [} followed by {@code [}, and a partial UTF-8 character becomes
 * {@code U+FFFD}. A partial escape sequence with parameters produces no key; it is no longer
 * waited for. The timer restarts with every byte that extends the pending sequence, so a sequence
 * that arrives in slow pieces still decodes.</p>
 * <p>The keys that a timeout reported stay reported, but the late rest of the sequence is still
 * recognized. After a timeout the decoder holds the bytes that can continue the sequence instead
 * of decoding them: after a lone ESC or {@code ESC [}, the bytes that can continue a paste start
 * {@code ESC [ 2 0 0 ~} or an SGR mouse report {@code ESC [ < Cb ; Cx ; Cy M}; after a sequence
 * with parameters, the bytes that can continue it, whatever sequence it is. If the held bytes
 * complete the sequence, the paste opens, or the mouse event or the key arrives. A byte that
 * cannot continue it ends the wait and is decoded as usual. The held bytes before it are dropped
 * where the same bytes without the pause would have been dropped too, which is the case for the
 * parameters of a sequence with parameters and for a broken mouse report from its {@code <} on;
 * otherwise they arrive as the keys they are. Held bytes have the escape timeout too: at the
 * first such pause they arrive as keys and the wait goes on, at the second the decoder stops
 * waiting and decodes everything as usual. A sequence therefore survives up to two pauses, the
 * one that timed it out and one more; the bytes before the second pause arrive as keys. A third
 * pause gives up, so text typed by hand after an Escape arrives as keys, each at most one escape
 * timeout late. After a sequence with parameters whose rest never comes, the wait has no time
 * limit until the next byte arrives: the next final byte ({@code 0x40} to {@code 0x7E}, which
 * includes every letter), however much later it is typed, is taken as the final byte of that
 * sequence instead of arriving as itself, and parameter bytes (digits, space and most
 * punctuation) that arrive before it without a pause of the escape timeout are taken with it.
 * Parameter bytes followed by such a pause arrive as keys at the pause, as described above, and
 * the second pause ends the wait. A control byte such as Enter ends it at once and is decoded as
 * usual.</p>
 * <p>A paste has a timeout of its own, {@link #PASTE_TIMEOUT}: a paste that receives no byte for
 * that long is ended, and its content so far is delivered. That is the way out of a paste whose
 * end marker never comes. The bytes that follow may still be the rest of the paste, so they are
 * held, for at most one second after the first of them: if the end marker arrives before they
 * pause for the escape timeout and within that second, they are delivered as one more
 * {@link PasteEvent}; otherwise they are decoded as keys, and from then on input is decoded as
 * usual. A rest that pauses again for the escape timeout, or that takes longer than one second to
 * arrive, is therefore decoded as keys up to that point; the decoder cannot tell it from keys
 * typed after a paste whose end marker was lost. Held bytes that end with a new paste start are
 * decoded as usual at once, so a key typed just before a new paste stays a key.</p>
 * <p>The decoder does not run a timer of its own. Its owner resolves an expired sequence by
 * calling {@link #checkTimeout()} when no input arrives; {@link #timeUntilTimeout()} says how
 * long a read may wait before that call is due. {@link #feed(byte[], int, int)} also resolves an
 * expired sequence first, so a late byte is never glued to it.</p>
 *
 * <h2>Methods - Quick Reference</h2>
 * <ul>
 *   <li>{@link #feed(byte[], int, int)} - decode bytes that were read;</li>
 *   <li>{@link #checkTimeout()} - resolve a pending sequence whose timeout has passed;</li>
 *   <li>{@link #timeUntilTimeout()} - how long until that is due, or empty if nothing is
 *       pending;</li>
 *   <li>{@link #escapeTimeout()} - the configured timeout.</li>
 * </ul>
 *
 * <h2>Time</h2>
 * <p>The decoder reads time from a nanosecond clock given to the constructor, by default
 * {@link System#nanoTime()}. Only differences between readings are used, so any monotonic source
 * works, and tests drive the decoder with a fake clock instead of sleeping. Every call of
 * {@code feed}, {@code checkTimeout} and {@code timeUntilTimeout} reads the clock exactly once,
 * after checking its arguments and before changing any state; a call that rejects its arguments
 * does not read it. A clock that goes backwards never expires a pending sequence.</p>
 *
 * <h2>Performance Notes</h2>
 * <p>Decoding is a single pass over the bytes with constant work per byte; a byte held after a
 * timeout is decoded at most once more. Escape sequence parameters are held in fixed buffers of
 * at most 65 bytes. Paste content, and bytes held after a paste timeout, are held until the paste
 * ends or 1 MiB of it has arrived, whichever comes first. Apart from the events themselves, a
 * call allocates one list for its result.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. The decoder is mutable and its state is confined to the thread that owns
 * it: all of its methods must be called by one thread at a time, and a hand-over between threads
 * needs external coordination. In practice the thread that reads the terminal feeds the decoder
 * and also calls {@link #checkTimeout()}. The returned events are immutable and may be passed to
 * any thread.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * try (Terminal terminal = Terminal.open();
 *      RawModeHandle raw = terminal.enterRawMode()) {
 *     RawByteChannel channel = terminal.channel();
 *     InputDecoder decoder = new InputDecoder();
 *     byte[] buffer = new byte[4096];
 *     boolean running = true;
 *     while (running) {
 *         Duration wait = decoder.timeUntilTimeout().orElse(Duration.ofMillis(100));
 *         int n = channel.read(buffer, 0, buffer.length, wait);
 *         if (n < 0) {
 *             break;
 *         }
 *         List<InputEvent> events = n > 0 ? decoder.feed(buffer, 0, n) : decoder.checkTimeout();
 *         for (InputEvent event : events) {
 *             if (event instanceof KeyEvent.CharKey(int codePoint, Modifiers modifiers)
 *                     && codePoint == 'q' && modifiers.isNone()) {
 *                 running = false;
 *             }
 *         }
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see InputEvent
 * @see KeyEvent
 * @see MouseEvent
 * @see PasteEvent
 * @since 0.1.0
 */
public final class InputDecoder {

    /**
     * The escape timeout of {@link #InputDecoder()}: 50 milliseconds.
     *
     * <p>Long enough for the bytes of one escape sequence to arrive together even over a slow
     * connection, short enough that a lone Escape press does not feel delayed.</p>
     */
    @NotNull
    public static final Duration DEFAULT_ESCAPE_TIMEOUT = Duration.ofMillis(50);

    /**
     * How long a bracketed paste may wait for its next byte before it is ended: 10 seconds.
     *
     * <p>A terminal sends a paste in one burst, so a pause this long means that the end marker is
     * not coming, or that the input stalled. The content received so far is then delivered as a
     * {@link PasteEvent}. The following bytes are held until they either end with the end marker,
     * and are delivered as the rest of the paste, or pause for the escape timeout, and are decoded
     * as keys; from then on keys arrive as usual. Every byte of the paste restarts the timer.</p>
     *
     * @since 0.1.1
     */
    @NotNull
    public static final Duration PASTE_TIMEOUT = Duration.ofSeconds(10);

    /** {@link #PASTE_TIMEOUT} in nanoseconds. */
    private static final long PASTE_TIMEOUT_NANOS = PASTE_TIMEOUT.toNanos();

    /**
     * How long the bytes after a paste timeout are held at most, counted from the first of them:
     * one second, in nanoseconds.
     *
     * <p>A pause of the escape timeout ends the hold earlier. This bound is for input that keeps
     * coming without such a pause, such as a held key that repeats: it arrives at the latest one
     * second late. A rest of the paste that takes longer to arrive is decoded as keys.</p>
     */
    private static final long PASTE_TAIL_LIMIT_NANOS = Duration.ofSeconds(1).toNanos();

    /**
     * The most paste content held before it is delivered as a {@link PasteEvent} of its own:
     * 1 MiB.
     *
     * <p>It bounds the memory a paste occupies, however long it is; a longer paste arrives as
     * several consecutive events.</p>
     */
    private static final int MAX_PASTE_CHUNK = 1 << 20;

    /** The escape byte, which is both the Escape key and the introducer of every escape sequence. */
    private static final int ESC = 0x1B;

    /** The code point reported for malformed or truncated UTF-8: {@code U+FFFD}. */
    private static final int REPLACEMENT = 0xFFFD;

    /**
     * The largest number of parameter and intermediate bytes kept for one {@code CSI} sequence.
     *
     * <p>Every sequence the decoder understands fits easily; a longer body is dropped rather than
     * grown, so hostile input cannot make the decoder allocate.</p>
     */
    private static final int MAX_BODY = 64;

    /**
     * The largest numeric parameter accepted in a {@code CSI} sequence.
     *
     * <p>Larger values are rejected before they can overflow an {@code int}; the whole sequence
     * is then dropped.</p>
     */
    private static final int MAX_PARAMETER = 65535;

    /** The value {@link #parseFields(int)} stores for a parameter that is empty, as in {@code CSI ; 5 A}. */
    private static final int ABSENT = -1;

    /** The end marker of a bracketed paste, {@code ESC [ 2 0 1 ~}, matched byte by byte inside a paste. */
    @NotNull
    private static final byte[] PASTE_END = {0x1B, '[', '2', '0', '1', '~'};

    /** The start marker of a bracketed paste, {@code ESC [ 2 0 0 ~}, recognized at the end of a paste tail. */
    @NotNull
    private static final byte[] PASTE_START = {0x1B, '[', '2', '0', '0', '~'};

    /**
     * The start marker of a bracketed paste without its ESC, {@code [ 2 0 0 ~}, matched in
     * {@link State#LATE_INTRODUCER}.
     */
    @NotNull
    private static final byte[] LATE_PASTE_START = {'[', '2', '0', '0', '~'};

    /**
     * What the next byte means for the bytes held in {@link State#LATE_INTRODUCER}, as decided by
     * {@link #lateVerdict(int)}.
     */
    private enum LateVerdict {
        /** The byte may still continue the sequence; it is held too. */
        CONTINUE,
        /** The byte is the final byte that completes the sequence. */
        COMPLETE,
        /** The byte cannot continue the sequence; the wait for its rest ends. */
        NONE
    }

    /**
     * The states of the decoder's byte-level state machine.
     *
     * <p>Every state other than {@link #GROUND} holds an unfinished sequence that a timeout can
     * resolve: {@link #PASTE} the paste timeout, the others the escape timeout.
     * {@link #LATE_INTRODUCER} and {@link #PASTE_TAIL} are entered only by a timeout, and hold a
     * timer only while they hold bytes.</p>
     */
    private enum State {
        /** Nothing is pending; the next byte starts a new key or sequence. */
        GROUND,
        /** An ESC was seen; the next byte decides between a sequence, Alt+key and Escape. */
        ESC_SEEN,
        /** Inside {@code ESC [}, collecting parameter and intermediate bytes until the final byte. */
        CSI_PARAMS,
        /** Inside a {@code CSI} sequence whose body was too long; skipping bytes until the final byte. */
        CSI_IGNORE,
        /** After {@code ESC O}; the next byte is the final byte of an {@code SS3} key. */
        SS3,
        /** After {@code ESC [ [}; the next byte is the final byte of a Linux console function key. */
        CONSOLE_FKEY,
        /** Inside a multi-byte UTF-8 character. */
        UTF8,
        /** Inside a bracketed paste; collecting content until the end marker. */
        PASTE,
        /**
         * After a timeout resolved a lone {@code ESC}, an {@code ESC [} or a {@code CSI} sequence
         * with parameters; holding the bytes that may still complete it, in {@code late}.
         */
        LATE_INTRODUCER,
        /**
         * After a paste ended by {@link InputDecoder#PASTE_TIMEOUT}; holding the bytes that may be its rest
         * until the end marker or a pause of the escape timeout.
         */
        PASTE_TAIL
    }

    /** The escape timeout as given to the constructor, returned by {@link #escapeTimeout()}. */
    @NotNull
    private final Duration escapeTimeout;

    /**
     * {@link #escapeTimeout} in nanoseconds, converted once by the constructor, which rejects a
     * timeout that does not fit into a {@code long}.
     */
    private final long timeoutNanos;

    /** The nanosecond time source; read once per public call that depends on time. */
    @NotNull
    private final LongSupplier clock;

    /** The byte-wise UTF-8 decoder for key input; its pending character is state {@link State#UTF8}. */
    @NotNull
    private final Utf8Decoder utf8 = new Utf8Decoder();

    /**
     * The parameter and intermediate bytes of the pending {@code CSI} sequence; only the first
     * {@link #bodyLength} bytes are valid.
     */
    @NotNull
    private final byte[] body = new byte[MAX_BODY];

    /**
     * The numeric parameters parsed from {@link #body} by {@link #parseFields(int)}.
     *
     * <p>One slot more than {@link #MAX_BODY}, because a body of {@code n} separators holds
     * {@code n + 1} fields.</p>
     */
    @NotNull
    private final int[] fields = new int[MAX_BODY + 1];

    /** The current state of the state machine. */
    @NotNull
    private State state = State.GROUND;

    /**
     * Whether an ESC was seen that may still turn out to be an Alt prefix for the next key.
     *
     * <p>When the byte after an ESC is neither {@code [} nor {@code O}, the ESC becomes this
     * prefix and the byte is decoded again with it pending; if that byte is another ESC, the
     * prefix stays pending for the sequence the second ESC starts. If a prefix was already
     * pending at that point, the two ESCs are reported as Alt+Escape and the prefix is cleared
     * instead. The prefix is consumed by {@link #emitKey(KeyEvent, List)} as Alt, by
     * {@link #nonKeyOutcome(List)} as a plain Escape, and cleared by
     * {@link #resolvePending(List)} and by an ESC in state {@link State#GROUND}.</p>
     */
    private boolean altPrefix;

    /** The number of bytes of {@link #body} that belong to the pending {@code CSI} sequence. */
    private int bodyLength;

    /**
     * Whether the sequence held in {@link State#LATE_INTRODUCER} had parameters when it timed out,
     * so that any final byte completes it; otherwise only a paste start or a mouse report does.
     */
    private boolean lateAnySequence;

    /**
     * The number of times held bytes of {@link State#LATE_INTRODUCER} paused for the escape
     * timeout; at the second time the decoder stops waiting for the rest.
     */
    private int latePauses;

    /**
     * The clock reading of the {@link #feed(byte[], int, int)} call that held the first byte of
     * a {@link State#PASTE_TAIL}; the origin of {@link #PASTE_TAIL_LIMIT_NANOS}.
     */
    private long tailSince;

    /** The number of leading bytes of {@link #PASTE_START} matched by the latest bytes of a paste tail. */
    private int tailStartMatch;

    /**
     * The bytes after the ESC of a sequence that a timeout resolved, in state
     * {@link State#LATE_INTRODUCER}: {@code [}, the parameters it had, and what followed. Only the first
     * {@link #lateLength} bytes are valid; one more than {@link #MAX_BODY}, because the
     * {@code [} is not part of the body.
     */
    @NotNull
    private final byte[] late = new byte[MAX_BODY + 1];

    /** The number of bytes of {@link #late} that belong to the sequence. */
    private int lateLength;

    /**
     * The number of leading bytes of {@link #late} that are accounted for: the {@code [} of an
     * Alt+{@code [}, the parameters of a sequence that produced no key, or bytes released as keys
     * by a timeout. The bytes after them are held.
     */
    private int lateReleased;

    /**
     * The content of the bracketed paste in progress, or the bytes held after a paste timeout in
     * state {@link State#PASTE_TAIL}; {@code null} whenever neither is in progress.
     */
    @Nullable
    private ByteArrayOutputStream pasteContent;

    /** The number of leading bytes of {@link #PASTE_END} matched by the most recent paste bytes. */
    private int endMatch;

    /**
     * The clock reading at the start of the last {@link #feed(byte[], int, int)} call that
     * decoded at least one byte while a sequence was left pending; the origin of the escape
     * timeout.
     */
    private long pendingSince;

    /**
     * Creates a decoder with {@link #DEFAULT_ESCAPE_TIMEOUT} and {@link System#nanoTime()} as its
     * clock.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * InputDecoder decoder = new InputDecoder();
     * }</pre>
     */
    public InputDecoder() {
        this(DEFAULT_ESCAPE_TIMEOUT, System::nanoTime);
    }

    /**
     * Creates a decoder with the given escape timeout and nanosecond clock.
     *
     * <p>{@link Duration#ZERO} is a legal timeout: a pending sequence then expires at the next
     * call, although a sequence that arrives within one {@code feed} call still decodes. The
     * clock behaves like {@link System#nanoTime()}: its absolute value is meaningless, only the
     * difference between two readings is used.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * long[] now = {0L};
     * InputDecoder decoder = new InputDecoder(Duration.ofMillis(35), () -> now[0]);
     * decoder.feed(new byte[] {0x1B}, 0, 1);
     * now[0] += Duration.ofMillis(35).toNanos();
     * List<InputEvent> events = decoder.checkTimeout(); // [SpecialKey[type=ESCAPE, ...]]
     * }</pre>
     *
     * @param escapeTimeout how long a started sequence may wait for its next byte; must not be
     *                      {@code null} or negative, and must be expressible in nanoseconds as a
     *                      {@code long}
     * @param nanoClock     the time source, in nanoseconds; must not be {@code null}
     * @throws NullPointerException     if {@code escapeTimeout} or {@code nanoClock} is
     *                                  {@code null}
     * @throws IllegalArgumentException if {@code escapeTimeout} is negative or too large to
     *                                  express in nanoseconds
     */
    public InputDecoder(@NotNull final Duration escapeTimeout, @NotNull final LongSupplier nanoClock) {
        Objects.requireNonNull(escapeTimeout, "escapeTimeout");
        Objects.requireNonNull(nanoClock, "nanoClock");
        if (escapeTimeout.isNegative()) {
            throw new IllegalArgumentException("escapeTimeout must not be negative: " + escapeTimeout);
        }
        this.escapeTimeout = escapeTimeout;
        this.timeoutNanos = toNanos(escapeTimeout);
        this.clock = nanoClock;
    }

    /**
     * Converts the escape timeout to nanoseconds for the constructor.
     *
     * <p>Converting once up front means no later call has to handle an overflow, and the
     * {@link ArithmeticException} of {@link Duration#toNanos()} is reported as the argument error
     * it is, with the original exception as its cause.</p>
     *
     * @param timeout the non-null, non-negative escape timeout
     * @return the timeout in nanoseconds
     * @throws IllegalArgumentException if the timeout does not fit into a {@code long} of
     *                                  nanoseconds
     */
    @Contract(pure = true)
    private static long toNanos(@NotNull final Duration timeout) {
        try {
            return timeout.toNanos();
        } catch (final ArithmeticException e) {
            throw new IllegalArgumentException(
                    "escapeTimeout is too large to express in nanoseconds: " + timeout, e);
        }
    }

    /**
     * Decodes the bytes {@code bytes[offset .. offset + length)} and returns the events they
     * complete.
     *
     * <p>The call works in three steps:</p>
     * <ol>
     *   <li>If a sequence is pending and its timeout has passed, it is resolved first, exactly as
     *       {@link #checkTimeout()} would resolve it.</li>
     *   <li>The bytes are decoded in order. An event is returned as soon as its last byte has
     *       been decoded; bytes of an unfinished sequence are kept for the next call.</li>
     *   <li>If a sequence is pending afterwards and at least one byte was decoded, its timeout
     *       restarts now.</li>
     * </ol>
     * <p>Events appear in the order in which their final byte, or their resolution, occurred. A
     * call with {@code length == 0} only performs step 1, like {@link #checkTimeout()}. The array
     * is not retained. Byte content never causes an exception: malformed or unsupported input is
     * replaced with {@code U+FFFD} or dropped.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * InputDecoder decoder = new InputDecoder();
     * byte[] first = {0x1B, '[', '1', ';'};
     * byte[] second = {'5', 'A'};
     * decoder.feed(first, 0, first.length);                    // [] - sequence incomplete
     * List<InputEvent> events = decoder.feed(second, 0, 2);   // [Ctrl+Up]
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Constant work per byte, plus one list for the result.</p>
     *
     * @param bytes  the bytes read from the terminal; must not be {@code null}
     * @param offset the index of the first byte to decode
     * @param length the number of bytes to decode; may be zero
     * @return the completed events in order, as an unmodifiable list; empty if none, never
     *         {@code null}
     * @throws NullPointerException      if {@code bytes} is {@code null}
     * @throws IndexOutOfBoundsException if {@code offset} or {@code length} is negative, or
     *                                   {@code offset + length} exceeds {@code bytes.length};
     *                                   the decoder is left unchanged
     */
    @NotNull
    @Unmodifiable
    public List<InputEvent> feed(@NotNull final byte[] bytes,
                                 @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
                                 @Range(from = 0, to = Integer.MAX_VALUE) final int length) {
        Objects.requireNonNull(bytes, "bytes");
        Objects.checkFromIndexSize(offset, length, bytes.length);
        final long now = this.clock.getAsLong();
        final List<InputEvent> out = new ArrayList<>();
        if (isExpired(now)) {
            expire(out, now);
        }
        final boolean emptyTail = this.state == State.PASTE_TAIL && !isPending();
        final int end = offset + length;
        for (int i = offset; i < end; i++) {
            process(bytes[i] & 0xFF, out);
        }
        if (length > 0 && isPending()) {
            this.pendingSince = now;
            if (emptyTail && this.state == State.PASTE_TAIL) {
                this.tailSince = now;
            }
        }
        return result(out);
    }

    /**
     * Resolves the pending sequence if its timeout has passed, and returns the resulting events.
     *
     * <p>A sequence has timed out when at least {@link #escapeTimeout()} has elapsed since the
     * last {@link #feed(byte[], int, int)} call that extended it. It is then resolved as
     * follows:</p>
     * <ul>
     *   <li>a lone ESC - Escape; two ESCs - Alt+Escape;</li>
     *   <li>{@code ESC [} - Alt+{@code [}; {@code ESC O} - Alt+{@code O} (with a preceding ESC:
     *       Alt+Escape followed by the plain character);</li>
     *   <li>{@code ESC [ [} - Alt+{@code [} followed by {@code [};</li>
     *   <li>an escape sequence with parameters but no final byte - no event (with a preceding ESC:
     *       Escape); a sequence too long to keep is dropped;</li>
     *   <li>a partial UTF-8 character - {@code U+FFFD}, with Alt if an ESC preceded it;</li>
     *   <li>a paste that received no byte for {@link #PASTE_TIMEOUT} - a {@link PasteEvent} with
     *       the content received so far; the bytes that follow are held as its possible rest;</li>
     *   <li>bytes held after a paste timeout, at a pause of the escape timeout or one second after
     *       the first of them - decoded as keys, as if they had just arrived;</li>
     *   <li>bytes held for the late rest of a sequence - the keys they are; at the second such
     *       pause the decoder stops waiting for the rest.</li>
     * </ul>
     * <p>After a lone ESC, an {@code ESC [}, a sequence with parameters and a paste, the decoder
     * keeps waiting for a late rest, as the class documentation describes; in every other case it
     * starts afresh.</p>
     * <p>When nothing is pending or the timeout has not passed yet, the call returns an empty list
     * and changes nothing. Calling it repeatedly is harmless.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * int n = channel.read(buffer, 0, buffer.length, decoder.timeUntilTimeout().orElse(poll));
     * List<InputEvent> events = n > 0 ? decoder.feed(buffer, 0, n) : decoder.checkTimeout();
     * }</pre>
     *
     * @return the zero to three events of the resolution, as an unmodifiable list; empty if
     *         nothing was resolved, never {@code null}
     */
    @NotNull
    @Unmodifiable
    public List<InputEvent> checkTimeout() {
        final long now = this.clock.getAsLong();
        if (!isExpired(now)) {
            return List.of();
        }
        final List<InputEvent> out = new ArrayList<>(2);
        expire(out, now);
        return result(out);
    }

    /**
     * Returns how long until the pending sequence times out.
     *
     * <p>The result is empty when no sequence is pending. It is {@link Duration#ZERO} once the
     * timeout has passed, and never more than the timeout of what is pending:
     * {@link #escapeTimeout()} for an escape sequence, a UTF-8 character or bytes held after a
     * timeout, {@link #PASTE_TIMEOUT} for a paste in progress. If the clock has gone backwards, it
     * is the full timeout. A reader loop uses it as the wait of its next read, so that
     * {@link #checkTimeout()} runs on time.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Duration wait = decoder.timeUntilTimeout().orElse(Duration.ofMillis(100));
     * int n = channel.read(buffer, 0, buffer.length, wait);
     * }</pre>
     *
     * @return the remaining time, between {@link Duration#ZERO} and the timeout of what is
     *         pending; or empty if nothing is pending; never {@code null}
     */
    @NotNull
    public Optional<Duration> timeUntilTimeout() {
        final long now = this.clock.getAsLong();
        if (!isPending()) {
            return Optional.empty();
        }
        final long timeout = currentTimeoutNanos();
        long remaining = timeout - Math.clamp(now - this.pendingSince, 0L, timeout);
        if (this.state == State.PASTE_TAIL) {
            remaining = Math.min(remaining,
                    PASTE_TAIL_LIMIT_NANOS - Math.clamp(now - this.tailSince, 0L, PASTE_TAIL_LIMIT_NANOS));
        }
        return Optional.of(Duration.ofNanos(remaining));
    }

    /**
     * Returns the escape timeout this decoder was created with.
     *
     * <p>Does not read the clock.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Duration timeout = new InputDecoder().escapeTimeout(); // PT0.05S
     * }</pre>
     *
     * @return the escape timeout; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Duration escapeTimeout() {
        return this.escapeTimeout;
    }

    /**
     * Wraps the events a public call collected into the list it returns.
     *
     * <p>The common case of no event returns the shared {@link List#of()} instead of allocating a
     * wrapper. The collecting list is local to the call and never touched again, so the
     * unmodifiable view cannot change afterwards.</p>
     *
     * @param out the events collected by the call; not retained by the decoder
     * @return an unmodifiable list with the events of {@code out}, in order
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private static List<InputEvent> result(@NotNull final List<InputEvent> out) {
        return out.isEmpty() ? List.of() : Collections.unmodifiableList(out);
    }

    /**
     * Returns whether an unfinished sequence is waiting that a timeout can resolve.
     *
     * <p>{@link State#LATE_INTRODUCER} and {@link State#PASTE_TAIL} do not count while they hold
     * no byte: they wait for the next byte without a timer.</p>
     *
     * @return {@code false} in {@link State#GROUND} and for a late introducer or paste tail
     *         without held bytes; {@code true} otherwise
     */
    @Contract(pure = true)
    private boolean isPending() {
        return switch (this.state) {
            case ESC_SEEN, SS3, CONSOLE_FKEY, UTF8, PASTE -> true;
            case CSI_PARAMS, CSI_IGNORE -> true;
            case LATE_INTRODUCER -> this.lateLength > this.lateReleased;
            case PASTE_TAIL -> this.endMatch > 0 || this.pasteContent.size() > 0;
            case GROUND -> false;
        };
    }

    /**
     * Returns the timeout of the pending sequence in nanoseconds.
     *
     * @return {@link #PASTE_TIMEOUT} in a paste, otherwise the escape timeout
     */
    @Contract(pure = true)
    private long currentTimeoutNanos() {
        return this.state == State.PASTE ? PASTE_TIMEOUT_NANOS : this.timeoutNanos;
    }

    /**
     * Returns whether a pending sequence has waited at least its timeout, or a paste tail has
     * been held for {@link #PASTE_TAIL_LIMIT_NANOS}.
     *
     * <p>A clock that went backwards yields a negative difference and therefore never expires a
     * sequence.</p>
     *
     * @param now the clock reading of the current public call
     * @return {@code true} if a sequence is pending and {@code now - pendingSince} is at least
     *         the timeout, or a paste tail is held and {@code now - tailSince} is at least its
     *         limit
     */
    @Contract(pure = true)
    private boolean isExpired(final long now) {
        // Subtraction rather than comparing now with pendingSince + timeout keeps a clock whose
        // readings wrap around Long.MAX_VALUE correct.
        if (!isPending()) {
            return false;
        }
        return now - this.pendingSince >= currentTimeoutNanos()
                || (this.state == State.PASTE_TAIL && now - this.tailSince >= PASTE_TAIL_LIMIT_NANOS);
    }

    /**
     * Runs one byte through the state machine.
     *
     * <p>A state handler returns {@code true} when it ended its state without consuming the
     * byte; the byte is then handed to the handler of the new state. That is how a byte that
     * breaks a sequence is still decoded as whatever it starts.</p>
     *
     * @param b   the unsigned byte, {@code 0..255}
     * @param out the list the resulting events are appended to
     */
    private void process(@Range(from = 0, to = 0xFF) final int b, @NotNull final List<InputEvent> out) {
        boolean reprocess;
        do {
            reprocess = switch (this.state) {
                case GROUND -> ground(b, out);
                case ESC_SEEN -> escSeen(b, out);
                case CSI_PARAMS -> csiParams(b, out);
                case CSI_IGNORE -> csiIgnore(b);
                case SS3 -> ss3(b, out);
                case CONSOLE_FKEY -> consoleFunctionKey(b, out);
                case UTF8 -> utf8(b, out);
                case PASTE -> paste(b, out);
                case LATE_INTRODUCER -> lateIntroducer(b, out);
                case PASTE_TAIL -> pasteTail(b, out);
            };
        } while (reprocess);
    }

    /**
     * Handles a byte in state {@link State#GROUND}: ESC starts a sequence, a byte from
     * {@code 0x80} feeds the UTF-8 decoder, and every other byte is a key by itself.
     *
     * <p>The C0 control bytes are mapped canonically, as listed in {@link KeyEvent}; a pending Alt
     * prefix is applied through {@link #emitKey(KeyEvent, List)}.</p>
     *
     * @param b   the unsigned byte
     * @param out the list the resulting events are appended to
     * @return always {@code false}: the byte is consumed
     */
    private boolean ground(@Range(from = 0, to = 0xFF) final int b, @NotNull final List<InputEvent> out) {
        if (b == ESC) {
            this.state = State.ESC_SEEN;
            this.altPrefix = false;
            return false;
        }
        if (b >= 0x80) {
            if (this.utf8.accept(b) == Utf8Decoder.INCOMPLETE) {
                this.state = State.UTF8;
            } else {
                emitKey(new KeyEvent.CharKey(REPLACEMENT, Modifiers.NONE), out);
            }
            return false;
        }
        final KeyEvent key;
        if (b == 0x0D) {
            key = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ENTER, Modifiers.NONE);
        } else if (b == 0x09) {
            key = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.NONE);
        } else if (b == 0x7F) {
            key = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.BACKSPACE, Modifiers.NONE);
        } else if (b == 0x08) {
            key = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.BACKSPACE, Modifiers.CONTROL);
        } else if (b == 0x00) {
            key = new KeyEvent.CharKey(' ', Modifiers.CONTROL);
        } else if (b >= 0x1C && b <= 0x1F) {
            key = new KeyEvent.CharKey(b + 0x40, Modifiers.CONTROL);
        } else if (b < 0x20) {
            key = new KeyEvent.CharKey('a' + b - 1, Modifiers.CONTROL);
        } else {
            key = new KeyEvent.CharKey(b, Modifiers.NONE);
        }
        emitKey(key, out);
        return false;
    }

    /**
     * Handles the byte after an ESC.
     *
     * <p>{@code [} and {@code O} start a {@code CSI} or {@code SS3} sequence. Any other byte makes
     * the ESC an Alt prefix (or, with a prefix already pending, reports both ESCs as Alt+Escape);
     * a further ESC then waits for its own next byte, and any other byte is decoded again in
     * state {@link State#GROUND}.</p>
     *
     * @param b   the unsigned byte
     * @param out the list the resulting events are appended to
     * @return {@code true} if the byte must be decoded again in state {@link State#GROUND}
     */
    private boolean escSeen(@Range(from = 0, to = 0xFF) final int b, @NotNull final List<InputEvent> out) {
        if (b == '[') {
            this.state = State.CSI_PARAMS;
            this.bodyLength = 0;
            return false;
        }
        if (b == 'O') {
            this.state = State.SS3;
            return false;
        }
        if (this.altPrefix) {
            out.add(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.ALT));
            this.altPrefix = false;
        } else {
            this.altPrefix = true;
        }
        if (b == ESC) {
            return false;
        }
        this.state = State.GROUND;
        return true;
    }

    /**
     * Handles a byte inside a multi-byte UTF-8 character.
     *
     * <p>A malformed character becomes {@code U+FFFD}; a byte that broke it is decoded again. A
     * well-formed C1 control is not a key, so it only settles a pending Alt prefix as Escape.</p>
     *
     * @param b   the unsigned byte
     * @param out the list the resulting events are appended to
     * @return {@code true} if the byte broke the character and must be decoded again in state
     *         {@link State#GROUND}
     */
    private boolean utf8(@Range(from = 0, to = 0xFF) final int b, @NotNull final List<InputEvent> out) {
        final int result = this.utf8.accept(b);
        if (result == Utf8Decoder.INCOMPLETE) {
            return false;
        }
        this.state = State.GROUND;
        if (result < 0) {
            emitKey(new KeyEvent.CharKey(REPLACEMENT, Modifiers.NONE), out);
            return result == Utf8Decoder.ERROR_RESTORE;
        }
        if (result >= 0x80 && result <= 0x9F) {
            // A C1 control encoded as UTF-8; no key produces one.
            nonKeyOutcome(out);
        } else {
            emitKey(new KeyEvent.CharKey(result, Modifiers.NONE), out);
        }
        return false;
    }

    /**
     * Handles a byte inside a {@code CSI} sequence.
     *
     * <p>Parameter and intermediate bytes ({@code 0x20..0x3F}) are collected; once the body is
     * full the sequence is abandoned and skipped in {@link State#CSI_IGNORE}. A {@code [} directly
     * after {@code ESC [} starts a function key of the Linux console, {@link State#CONSOLE_FKEY}.
     * Any other final byte ({@code 0x40..0x7E}) dispatches the sequence. Any other byte aborts it:
     * {@code ESC [} with an empty body becomes Alt+{@code [}, a sequence with a body is dropped,
     * and the byte is decoded again.</p>
     *
     * @param b   the unsigned byte
     * @param out the list the resulting events are appended to
     * @return {@code true} if the byte aborted the sequence and must be decoded again
     */
    private boolean csiParams(@Range(from = 0, to = 0xFF) final int b, @NotNull final List<InputEvent> out) {
        if (b >= 0x20 && b <= 0x3F) {
            if (this.bodyLength == MAX_BODY) {
                nonKeyOutcome(out);
                this.bodyLength = 0;
                this.state = State.CSI_IGNORE;
            } else {
                this.body[this.bodyLength++] = (byte) b;
            }
            return false;
        }
        if (b == '[' && this.bodyLength == 0) {
            // The Linux console sends F1-F5 as ESC [ [ A to ESC [ [ E, which ECMA-48 would read
            // as a sequence that ends at the second [.
            this.state = State.CONSOLE_FKEY;
            return false;
        }
        if (b >= 0x40 && b <= 0x7E) {
            this.state = State.GROUND;
            dispatchCsi(b, out);
            this.bodyLength = 0;
            return false;
        }
        if (this.bodyLength == 0) {
            resolvePending(out);
        } else {
            nonKeyOutcome(out);
            this.bodyLength = 0;
            this.state = State.GROUND;
        }
        return true;
    }

    /**
     * Handles a byte of a {@code CSI} sequence whose body did not fit into {@link #body}.
     *
     * <p>The rest of the sequence is skipped up to and including its final byte, so that its
     * parameters are not decoded as characters. Any byte that can be neither a parameter nor a
     * final byte ends the skip and is decoded again.</p>
     *
     * @param b the unsigned byte
     * @return {@code true} if the byte ended the skip without being a final byte and must be
     *         decoded again in state {@link State#GROUND}
     */
    private boolean csiIgnore(@Range(from = 0, to = 0xFF) final int b) {
        if (b >= 0x20 && b <= 0x3F) {
            return false;
        }
        this.state = State.GROUND;
        return !(b >= 0x40 && b <= 0x7E);
    }

    /**
     * Handles the byte after {@code ESC O}.
     *
     * <p>A final byte is looked up as an application-mode cursor key, Home, End, keypad Enter or
     * F1-F4; an unknown final byte is dropped. Any other byte resolves {@code ESC O} as
     * Alt+{@code O}, exactly like a timeout, and is decoded again.</p>
     *
     * @param b   the unsigned byte
     * @param out the list the resulting events are appended to
     * @return {@code true} if the byte is not a final byte and must be decoded again in state
     *         {@link State#GROUND}
     */
    private boolean ss3(@Range(from = 0, to = 0xFF) final int b, @NotNull final List<InputEvent> out) {
        if (!(b >= 0x40 && b <= 0x7E)) {
            resolvePending(out);
            return true;
        }
        this.state = State.GROUND;
        switch (b) {
            case 'A' -> emitSpecial(KeyEvent.SpecialKeyType.UP, Modifiers.NONE, out);
            case 'B' -> emitSpecial(KeyEvent.SpecialKeyType.DOWN, Modifiers.NONE, out);
            case 'C' -> emitSpecial(KeyEvent.SpecialKeyType.RIGHT, Modifiers.NONE, out);
            case 'D' -> emitSpecial(KeyEvent.SpecialKeyType.LEFT, Modifiers.NONE, out);
            case 'H' -> emitSpecial(KeyEvent.SpecialKeyType.HOME, Modifiers.NONE, out);
            case 'F' -> emitSpecial(KeyEvent.SpecialKeyType.END, Modifiers.NONE, out);
            case 'M' -> emitSpecial(KeyEvent.SpecialKeyType.ENTER, Modifiers.NONE, out);
            case 'P', 'Q', 'R', 'S' -> emitKey(new KeyEvent.FunctionKey(b - 'P' + 1, Modifiers.NONE), out);
            default -> nonKeyOutcome(out);
        }
        return false;
    }

    /**
     * Handles the byte after {@code ESC [ [}, the prefix of F1-F5 on the Linux console.
     *
     * <p>{@code A} to {@code E} are F1 to F5; another final byte drops the sequence. Any other
     * byte resolves {@code ESC [ [} exactly like a timeout, as Alt+{@code [} followed by
     * {@code [}, and is decoded again.</p>
     *
     * @param b   the unsigned byte
     * @param out the list the resulting events are appended to
     * @return {@code true} if the byte is not a final byte and must be decoded again in state
     *         {@link State#GROUND}
     */
    private boolean consoleFunctionKey(@Range(from = 0, to = 0xFF) final int b,
                                       @NotNull final List<InputEvent> out) {
        if (!(b >= 0x40 && b <= 0x7E)) {
            resolvePending(out);
            return true;
        }
        this.state = State.GROUND;
        if (b >= 'A' && b <= 'E') {
            emitKey(new KeyEvent.FunctionKey(b - 'A' + 1, Modifiers.NONE), out);
        } else {
            nonKeyOutcome(out);
        }
        return false;
    }

    /**
     * Handles a byte inside a bracketed paste.
     *
     * <p>Bytes that may belong to the end marker are held back in {@link #endMatch} rather than
     * written, so that the marker never ends up in the content, even when it arrives split across
     * calls. On a mismatch the held-back prefix is written as content. The finished content is
     * decoded as UTF-8 in one piece; content beyond {@link #MAX_PASTE_CHUNK} is delivered ahead
     * by {@link #flushPasteChunk(List)}. In {@link State#PASTE_TAIL} the same matching applies,
     * except that an end marker without content before it delivers no event, because the content
     * before the timeout has already been delivered.</p>
     *
     * @param b   the unsigned byte
     * @param out the list the paste events are appended to
     * @return always {@code false}: every byte is consumed
     */
    private boolean paste(@Range(from = 0, to = 0xFF) final int b, @NotNull final List<InputEvent> out) {
        if (b == PASTE_END[this.endMatch]) {
            this.endMatch++;
            if (this.endMatch == PASTE_END.length) {
                final byte[] content = this.pasteContent.toByteArray();
                if (content.length > 0 || this.state == State.PASTE) {
                    out.add(new PasteEvent(Utf8Decoder.decode(content, 0, content.length)));
                }
                this.pasteContent = null;
                this.endMatch = 0;
                this.state = State.GROUND;
            }
            return false;
        }
        flushPasteChunk(out);
        this.pasteContent.write(PASTE_END, 0, this.endMatch);
        // ESC occurs only at the start of the end marker, so a mismatch can restart the match
        // only at this byte; no longer prefix of the marker can be lost.
        if (b == ESC) {
            this.endMatch = 1;
        } else {
            this.endMatch = 0;
            this.pasteContent.write(b);
        }
        return false;
    }

    /**
     * Handles a byte after a paste that {@link #PASTE_TIMEOUT} ended, while it may still be the
     * rest of that paste.
     *
     * <p>The byte is held and matched against the end marker exactly as in a paste, by
     * {@link #paste(int, List)}; the end marker delivers the held bytes as a {@link PasteEvent}.
     * Held bytes that end with the start marker, as {@link #tailStartMatch} tracks, are not a
     * rest: a new paste begins, so they are
     * decoded as usual at once by {@link #replayTail(List)}, which leaves the decoder in that
     * paste. Held bytes of {@link #MAX_PASTE_CHUNK} are the rest of the old paste, because nobody
     * types that much in the time a tail is held. A pause, or the end of
     * {@link #PASTE_TAIL_LIMIT_NANOS}, ends the tail in {@link #expire(List, long)} instead.</p>
     *
     * @param b   the unsigned byte
     * @param out the list the events are appended to
     * @return {@code true} if the tail became a paste and the byte must be decoded again in state
     *         {@link State#PASTE}
     */
    private boolean pasteTail(@Range(from = 0, to = 0xFF) final int b, @NotNull final List<InputEvent> out) {
        if (this.pasteContent.size() >= MAX_PASTE_CHUNK) {
            this.state = State.PASTE;
            return true;
        }
        if (b == PASTE_START[this.tailStartMatch]) {
            this.tailStartMatch++;
        } else {
            // ESC occurs only at the start of the marker, as in paste(int, List).
            this.tailStartMatch = b == ESC ? 1 : 0;
        }
        paste(b, out);
        if (this.state == State.PASTE_TAIL && this.tailStartMatch == PASTE_START.length) {
            replayTail(out);
        }
        return false;
    }

    /**
     * Ends a paste tail: its held bytes are not the rest of the paste, so they are decoded from
     * {@link State#GROUND} as if they had just arrived.
     *
     * <p>The held bytes can leave a new sequence pending; its timer is the one of the tail, so
     * {@link #expire(List, long)} resolves it at once if it has waited long enough.</p>
     *
     * @param out the list the decoded events are appended to
     */
    private void replayTail(@NotNull final List<InputEvent> out) {
        this.pasteContent.write(PASTE_END, 0, this.endMatch);
        final byte[] held = this.pasteContent.toByteArray();
        this.pasteContent = null;
        this.endMatch = 0;
        this.state = State.GROUND;
        for (final byte b : held) {
            process(b & 0xFF, out);
        }
    }

    /**
     * Handles a byte while the decoder waits for the late rest of a sequence that a timeout
     * resolved.
     *
     * <p>A byte that may continue the sequence is held. A byte that completes it dispatches the
     * sequence through {@link #dispatchCsi(int, List)}, which opens a paste, reports a mouse event
     * or a key, or drops it; the held bytes were part of it and produce no key. Any other byte ends
     * the wait: the held bytes are dropped or released as keys, as
     * {@link #heldBytesAreSequence()} decides. The byte is then decoded again in state
     * {@link State#GROUND}, except a final byte of a dropped sequence, which is dropped with it.</p>
     *
     * @param b   the unsigned byte
     * @param out the list the resulting events are appended to
     * @return {@code true} if the byte must be decoded again in state {@link State#GROUND}
     */
    private boolean lateIntroducer(@Range(from = 0, to = 0xFF) final int b, @NotNull final List<InputEvent> out) {
        return switch (lateVerdict(b)) {
            case CONTINUE -> {
                this.late[this.lateLength++] = (byte) b;
                yield false;
            }
            case COMPLETE -> {
                this.bodyLength = this.lateLength - 1;
                System.arraycopy(this.late, 1, this.body, 0, this.bodyLength);
                endLate();
                this.state = State.GROUND;
                dispatchCsi(b, out);
                this.bodyLength = 0;
                yield false;
            }
            case NONE -> {
                final boolean sequence = heldBytesAreSequence();
                if (!sequence) {
                    releaseLate(out);
                }
                endLate();
                this.state = State.GROUND;
                // A dropped sequence takes a final byte with it, as it would without the pause.
                yield !(sequence && b >= 0x40 && b <= 0x7E);
            }
        };
    }

    /**
     * Returns whether the held bytes of {@link State#LATE_INTRODUCER} are dropped rather than
     * released as keys when a byte ends the wait.
     *
     * <p>They are dropped where the same bytes without the pause would have been dropped: after a
     * sequence with parameters they are more of its parameters, and after a lone ESC or
     * {@code ESC [} a held run from {@code <} on is a broken mouse report. Other held bytes after
     * a lone ESC or {@code ESC [} are a {@code [} or the start of {@code 2 0 0 ~}, which arrive as
     * keys, as typed text would.</p>
     *
     * @return {@code true} if the held bytes are dropped
     */
    @Contract(pure = true)
    private boolean heldBytesAreSequence() {
        if (this.lateAnySequence) {
            return true;
        }
        return this.lateLength > 1 && this.late[1] == '<' && this.lateReleased <= 1;
    }

    /**
     * Decides what the next byte means for the bytes held in {@link State#LATE_INTRODUCER}.
     *
     * <p>After a sequence with parameters, any parameter byte continues it and any final byte
     * completes it, as without the pause. After a lone ESC or {@code ESC [}, only two sequences
     * are waited for, because only their late rest would otherwise turn into keys that no key
     * press sends: the paste start {@code [ 2 0 0 ~} and the SGR mouse report {@code [ <} digits
     * and two {@code ;} {@code M} or {@code m}. A byte that does not fit into {@link #late} ends
     * the wait.</p>
     *
     * @param b the unsigned byte
     * @return the verdict; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private LateVerdict lateVerdict(@Range(from = 0, to = 0xFF) final int b) {
        final int n = this.lateLength;
        if (this.lateAnySequence) {
            if (b >= 0x20 && b <= 0x3F) {
                return n < this.late.length ? LateVerdict.CONTINUE : LateVerdict.NONE;
            }
            return b >= 0x40 && b <= 0x7E ? LateVerdict.COMPLETE : LateVerdict.NONE;
        }
        if (n == 0) {
            return b == '[' ? LateVerdict.CONTINUE : LateVerdict.NONE;
        }
        if (n == 1) {
            return b == LATE_PASTE_START[1] || b == '<' ? LateVerdict.CONTINUE : LateVerdict.NONE;
        }
        if (this.late[1] != '<') {
            if (b != LATE_PASTE_START[n]) {
                return LateVerdict.NONE;
            }
            return n == LATE_PASTE_START.length - 1 ? LateVerdict.COMPLETE : LateVerdict.CONTINUE;
        }
        if ((b >= '0' && b <= '9') || b == ';') {
            return n < this.late.length ? LateVerdict.CONTINUE : LateVerdict.NONE;
        }
        return (b == 'M' || b == 'm') && hasMouseReportShape() ? LateVerdict.COMPLETE : LateVerdict.NONE;
    }

    /**
     * Returns whether the held bytes after {@code [ <} are three non-empty fields of digits
     * separated by {@code ;}, the shape of an SGR mouse report.
     *
     * @return {@code true} if they have that shape
     */
    @Contract(pure = true)
    private boolean hasMouseReportShape() {
        int separators = 0;
        boolean fieldEmpty = true;
        for (int i = 2; i < this.lateLength; i++) {
            if (this.late[i] == ';') {
                if (fieldEmpty) {
                    return false;
                }
                separators++;
                fieldEmpty = true;
            } else {
                fieldEmpty = false;
            }
        }
        return separators == 2 && !fieldEmpty;
    }

    /**
     * Reports the held bytes of {@link State#LATE_INTRODUCER} as the keys they are, without
     * leaving the state, so that later bytes can still complete the sequence.
     *
     * @param out the list the keys are appended to
     */
    private void releaseLate(@NotNull final List<InputEvent> out) {
        for (int i = this.lateReleased; i < this.lateLength; i++) {
            emitKey(new KeyEvent.CharKey(this.late[i], Modifiers.NONE), out);
        }
        this.lateReleased = this.lateLength;
    }

    /**
     * Starts waiting in {@link State#LATE_INTRODUCER} for the rest of a sequence that a timeout
     * resolved, with the first {@code length} bytes of {@link #late} already accounted for: as
     * keys that were reported, or as parameters that produced no key.
     *
     * @param length      the number of bytes of {@link #late} that are set
     * @param anySequence whether the sequence had parameters, so that any final byte completes it
     */
    private void startLate(@Range(from = 0, to = MAX_BODY + 1) final int length, final boolean anySequence) {
        this.state = State.LATE_INTRODUCER;
        this.lateLength = length;
        this.lateReleased = length;
        this.lateAnySequence = anySequence;
        this.latePauses = 0;
    }

    /** Forgets the bytes of {@link State#LATE_INTRODUCER}; the caller sets the next state. */
    private void endLate() {
        this.lateLength = 0;
        this.lateReleased = 0;
        this.lateAnySequence = false;
        this.latePauses = 0;
    }

    /**
     * Resolves the pending sequence whose timeout has passed, for {@link #feed(byte[], int, int)}
     * and {@link #checkTimeout()}.
     *
     * <p>Unlike the handlers, which end a sequence because of the byte they see, a timeout may be
     * followed by the late rest of the sequence. So a lone ESC, an {@code ESC [} and a
     * {@code CSI} sequence with parameters continue in {@link State#LATE_INTRODUCER} after their
     * keys, if any, are reported, and a paste ended by {@link #PASTE_TIMEOUT} continues in
     * {@link State#PASTE_TAIL}. Held bytes of a late introducer are released as keys at their
     * first pause; at the second the wait ends. Held bytes of a paste tail are decoded as keys.
     * Everything else, a {@code CSI} sequence too long to keep included, is resolved by
     * {@link #resolvePending(List)}.</p>
     *
     * <p>Resolving held bytes can leave a new sequence pending whose bytes arrived when the held
     * ones did; it is resolved too if its own timeout has passed since then. The loop ends: each
     * round leaves either a state without a timer or a sequence that has not expired.</p>
     *
     * @param out the list the resolved events are appended to
     * @param now the clock reading of the current public call
     */
    private void expire(@NotNull final List<InputEvent> out, final long now) {
        do {
            switch (this.state) {
                case ESC_SEEN -> {
                    resolvePending(out);
                    startLate(0, false);
                }
                case CSI_PARAMS -> {
                    final int length = this.bodyLength;
                    this.late[0] = '[';
                    System.arraycopy(this.body, 0, this.late, 1, length);
                    resolvePending(out);
                    startLate(length + 1, length > 0);
                }
                case LATE_INTRODUCER -> {
                    releaseLate(out);
                    if (++this.latePauses == 2) {
                        endLate();
                        this.state = State.GROUND;
                    }
                }
                case PASTE -> {
                    resolvePending(out);
                    this.state = State.PASTE_TAIL;
                    this.pasteContent = new ByteArrayOutputStream();
                    this.tailStartMatch = 0;
                }
                case PASTE_TAIL -> replayTail(out);
                case CSI_IGNORE, SS3, CONSOLE_FKEY, UTF8, GROUND -> resolvePending(out);
            }
        } while (isExpired(now));
    }

    /**
     * Delivers the paste content held so far as a {@link PasteEvent} of its own if it has reached
     * {@link #MAX_PASTE_CHUNK} bytes and more content is about to be added, so that a paste never
     * holds more than that plus the few bytes of one step.
     *
     * <p>The content is cut before a UTF-8 character that is still incomplete, and the bytes of
     * that character are kept for the next event; the events together therefore hold exactly the
     * text that one event for the whole content would hold.</p>
     *
     * @param out the list the event is appended to
     */
    private void flushPasteChunk(@NotNull final List<InputEvent> out) {
        if (this.pasteContent.size() < MAX_PASTE_CHUNK) {
            return;
        }
        final byte[] content = this.pasteContent.toByteArray();
        final int cut = completeCharactersEnd(content);
        out.add(new PasteEvent(Utf8Decoder.decode(content, 0, cut)));
        this.pasteContent = new ByteArrayOutputStream();
        this.pasteContent.write(content, cut, content.length - cut);
    }

    /**
     * Returns the length of the longest prefix of {@code content} that does not end inside an
     * incomplete UTF-8 character.
     *
     * <p>Only a lead byte among the last three bytes can start a character that is not yet
     * complete. Decoding restarts in its initial state at any lead byte, so the prefix and the
     * rest decode to the same text as the whole content.</p>
     *
     * @param content the paste content
     * @return the index at which the incomplete last character starts, or {@code content.length}
     *         if the content does not end inside a character
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    private static int completeCharactersEnd(@NotNull final byte[] content) {
        final int length = content.length;
        for (int i = length - 1; i >= Math.max(0, length - 3); i--) {
            final int b = content[i] & 0xFF;
            if ((b & 0xC0) == 0x80) {
                continue;
            }
            final int size;
            if (b >= 0xF0 && b <= 0xF4) {
                size = 4;
            } else if (b >= 0xE0 && b <= 0xEF) {
                size = 3;
            } else if (b >= 0xC2 && b <= 0xDF) {
                size = 2;
            } else {
                size = 1;
            }
            return i + size > length ? i : length;
        }
        return length;
    }

    /**
     * Resolves whatever sequence is pending as keys and returns the decoder to
     * {@link State#GROUND}.
     *
     * <p>Shared by the timeouts and by the handlers that see a byte which cannot continue the
     * sequence, so both paths resolve a partial sequence identically; the table is in
     * {@link #checkTimeout()}. A {@code CSI} sequence with parameters, or one too long to keep,
     * produces no key; after a timeout {@link #expire(List, long)} keeps waiting for its rest
     * instead of calling this method.</p>
     *
     * @param out the list the resolved events are appended to
     */
    private void resolvePending(@NotNull final List<InputEvent> out) {
        switch (this.state) {
            case ESC_SEEN -> out.add(new KeyEvent.SpecialKey(
                    KeyEvent.SpecialKeyType.ESCAPE, this.altPrefix ? Modifiers.ALT : Modifiers.NONE));
            case CSI_PARAMS -> {
                if (this.bodyLength == 0) {
                    introducerAsAltKey('[', out);
                } else {
                    nonKeyOutcome(out);
                }
            }
            case CSI_IGNORE -> nonKeyOutcome(out);
            case SS3 -> introducerAsAltKey('O', out);
            case CONSOLE_FKEY -> {
                introducerAsAltKey('[', out);
                out.add(new KeyEvent.CharKey('[', Modifiers.NONE));
            }
            case UTF8 -> emitKey(new KeyEvent.CharKey(REPLACEMENT, Modifiers.NONE), out);
            case PASTE -> {
                this.pasteContent.write(PASTE_END, 0, this.endMatch);
                final byte[] content = this.pasteContent.toByteArray();
                this.pasteContent = null;
                this.endMatch = 0;
                out.add(new PasteEvent(Utf8Decoder.decode(content, 0, content.length)));
            }
            case LATE_INTRODUCER -> {
                releaseLate(out);
                endLate();
            }
            case PASTE_TAIL -> {
                replayTail(out);
                return;
            }
            case GROUND -> {
            }
        }
        this.state = State.GROUND;
        this.altPrefix = false;
        this.utf8.reset();
        this.bodyLength = 0;
    }

    /**
     * Reports an unfinished {@code ESC [} or {@code ESC O} as the key Alt+introducer.
     *
     * <p>With a pending Alt prefix there were two ESCs: the first one is Alt+Escape, and the
     * introducer is then a plain character.</p>
     *
     * @param introducer the second byte of the sequence, {@code [} or {@code O}
     * @param out        the list the events are appended to
     */
    private void introducerAsAltKey(final int introducer, @NotNull final List<InputEvent> out) {
        if (this.altPrefix) {
            out.add(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.ALT));
            out.add(new KeyEvent.CharKey(introducer, Modifiers.NONE));
        } else {
            out.add(new KeyEvent.CharKey(introducer, Modifiers.ALT));
        }
    }

    /**
     * Interprets a complete {@code CSI} sequence from {@link #body} and its final byte.
     *
     * <p>A leading private marker ({@code <}, {@code =}, {@code >} or {@code ?}) selects a
     * separate family: only {@code <} with {@code M} or {@code m}, the SGR mouse report, is
     * understood. Without a marker the final byte selects a key. Everything else, including a
     * body that does not parse, is dropped.</p>
     *
     * @param finalByte the final byte, {@code 0x40..0x7E}
     * @param out       the list the resulting events are appended to
     */
    private void dispatchCsi(@Range(from = 0x40, to = 0x7E) final int finalByte,
                             @NotNull final List<InputEvent> out) {
        final int marker = this.bodyLength > 0 && this.body[0] >= '<' && this.body[0] <= '?' ? this.body[0] : 0;
        final int count = parseFields(marker == 0 ? 0 : 1);
        if (count < 0) {
            nonKeyOutcome(out);
            return;
        }
        if (marker != 0) {
            if (marker == '<' && (finalByte == 'M' || finalByte == 'm')) {
                sgrMouse(finalByte, count, out);
            } else {
                nonKeyOutcome(out);
            }
            return;
        }
        switch (finalByte) {
            case '~' -> tildeKey(count, out);
            case 'A' -> cursorLikeKey(count, KeyEvent.SpecialKeyType.UP, out);
            case 'B' -> cursorLikeKey(count, KeyEvent.SpecialKeyType.DOWN, out);
            case 'C' -> cursorLikeKey(count, KeyEvent.SpecialKeyType.RIGHT, out);
            case 'D' -> cursorLikeKey(count, KeyEvent.SpecialKeyType.LEFT, out);
            case 'H' -> cursorLikeKey(count, KeyEvent.SpecialKeyType.HOME, out);
            case 'F' -> cursorLikeKey(count, KeyEvent.SpecialKeyType.END, out);
            case 'P', 'Q', 'R', 'S' -> {
                if (hasCursorKeyFields(count)) {
                    emitKey(new KeyEvent.FunctionKey(finalByte - 'P' + 1, fieldModifiers(count)), out);
                } else {
                    nonKeyOutcome(out);
                }
            }
            case 'Z' -> {
                if (hasCursorKeyFields(count)) {
                    emitSpecial(KeyEvent.SpecialKeyType.TAB, Modifiers.SHIFT.plus(fieldModifiers(count)), out);
                } else {
                    nonKeyOutcome(out);
                }
            }
            default -> nonKeyOutcome(out);
        }
    }

    /**
     * Splits the body from {@code start} on {@code ;} into {@code fields}.
     *
     * <p>An empty field is stored as {@link #ABSENT}. A body without bytes after {@code start}
     * has no fields at all, while a body of {@code n} separators has {@code n + 1} absent
     * fields, which is how {@code CSI ; A} differs from {@code CSI A}.</p>
     *
     * @param start the index of the first body byte to parse: {@code 1} after a private marker,
     *              otherwise {@code 0}
     * @return the field count, or {@code -1} if the body holds anything but digits and separators
     *         (intermediate bytes, {@code :}, a private marker after the first byte) or a value
     *         above {@code MAX_PARAMETER}
     */
    @Range(from = -1, to = MAX_BODY + 1)
    private int parseFields(@Range(from = 0, to = 1) final int start) {
        if (start == this.bodyLength) {
            return 0;
        }
        int count = 0;
        int value = ABSENT;
        for (int i = start; i < this.bodyLength; i++) {
            final int c = this.body[i];
            if (c == ';') {
                this.fields[count++] = value;
                value = ABSENT;
            } else if (c >= '0' && c <= '9') {
                value = (value == ABSENT ? 0 : value) * 10 + (c - '0');
                if (value > MAX_PARAMETER) {
                    return -1;
                }
            } else {
                return -1;
            }
        }
        this.fields[count++] = value;
        return count;
    }

    /**
     * Returns whether the parsed fields have the shape of a cursor-style key: no field, or one or
     * two fields whose first one is absent or {@code 1}.
     *
     * <p>xterm sends a modified cursor key as {@code CSI 1 ; m X}. Rejecting any other first
     * field keeps reports that share the final byte, such as the cursor position report
     * {@code CSI row ; column R}, from being decoded as keys.</p>
     *
     * @param count the field count returned by {@link #parseFields(int)}
     * @return {@code true} if the fields fit a cursor-style key
     */
    @Contract(pure = true)
    private boolean hasCursorKeyFields(@Range(from = 0, to = MAX_BODY + 1) final int count) {
        return count == 0 || (count <= 2 && (this.fields[0] == ABSENT || this.fields[0] == 1));
    }

    /**
     * Returns the modifiers of the xterm modifier parameter in the second field.
     *
     * @param count the field count returned by {@link #parseFields(int)}
     * @return the decoded modifiers, or {@link Modifiers#NONE} if there is no second field
     */
    @Contract(pure = true)
    @NotNull
    private Modifiers fieldModifiers(@Range(from = 0, to = MAX_BODY + 1) final int count) {
        return count >= 2 ? xtermModifiers(this.fields[1]) : Modifiers.NONE;
    }

    /**
     * Decodes an xterm modifier parameter: {@code 1} plus a bit mask of Shift ({@code 1}), Alt
     * ({@code 2}), Control ({@code 4}) and Meta ({@code 8}).
     *
     * <p>Only the low four bits of {@code code - 1} are used, so values above {@code 16} wrap
     * around instead of being rejected.</p>
     *
     * @param code the parameter value, or {@link #ABSENT}
     * @return the modifiers; {@link Modifiers#NONE} for an absent value, {@code 0} or {@code 1}
     */
    @Contract(pure = true)
    @NotNull
    private static Modifiers xtermModifiers(final int code) {
        if (code == ABSENT || code <= 1) {
            return Modifiers.NONE;
        }
        final int bits = (code - 1) & 0xF;
        return new Modifiers((bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0, (bits & 8) != 0);
    }

    /**
     * Reports a cursor-style special key if the fields have the right shape, and drops the
     * sequence otherwise.
     *
     * @param count the field count returned by {@link #parseFields(int)}
     * @param type  the key the final byte stands for
     * @param out   the list the resulting events are appended to
     */
    private void cursorLikeKey(@Range(from = 0, to = MAX_BODY + 1) final int count,
                               @NotNull final KeyEvent.SpecialKeyType type,
                               @NotNull final List<InputEvent> out) {
        if (hasCursorKeyFields(count)) {
            emitSpecial(type, fieldModifiers(count), out);
        } else {
            nonKeyOutcome(out);
        }
    }

    /**
     * Interprets a {@code CSI n ~} or {@code CSI n ; m ~} sequence.
     *
     * <p>{@code n} selects an editing key, a function key or, as {@code CSI 200 ~} without a
     * modifier field, the start of a bracketed paste; {@code m} is the xterm modifier parameter.
     * Anything else is dropped.</p>
     *
     * @param count the field count returned by {@link #parseFields(int)}
     * @param out   the list the resulting events are appended to
     */
    private void tildeKey(@Range(from = 0, to = MAX_BODY + 1) final int count, @NotNull final List<InputEvent> out) {
        if (count < 1 || count > 2 || this.fields[0] == ABSENT) {
            nonKeyOutcome(out);
            return;
        }
        final int code = this.fields[0];
        if (code == 200 && count == 1) {
            nonKeyOutcome(out);
            this.state = State.PASTE;
            this.pasteContent = new ByteArrayOutputStream();
            this.endMatch = 0;
            return;
        }
        final Modifiers modifiers = fieldModifiers(count);
        switch (code) {
            case 1, 7 -> emitSpecial(KeyEvent.SpecialKeyType.HOME, modifiers, out);
            case 2 -> emitSpecial(KeyEvent.SpecialKeyType.INSERT, modifiers, out);
            case 3 -> emitSpecial(KeyEvent.SpecialKeyType.DELETE, modifiers, out);
            case 4, 8 -> emitSpecial(KeyEvent.SpecialKeyType.END, modifiers, out);
            case 5 -> emitSpecial(KeyEvent.SpecialKeyType.PAGE_UP, modifiers, out);
            case 6 -> emitSpecial(KeyEvent.SpecialKeyType.PAGE_DOWN, modifiers, out);
            default -> {
                final int number = functionKeyNumber(code);
                if (number > 0) {
                    emitKey(new KeyEvent.FunctionKey(number, modifiers), out);
                } else {
                    nonKeyOutcome(out);
                }
            }
        }
    }

    /**
     * Maps the VT220/xterm {@code CSI n ~} code to a function key number.
     *
     * <p>The codes have gaps (16, 22, 27 and 30 are unused), so the mapping is a table rather
     * than arithmetic.</p>
     *
     * @param code the first parameter of the sequence
     * @return the function key number {@code 1..20}, or {@code 0} if the code is not mapped
     */
    @Contract(pure = true)
    @Range(from = 0, to = 20)
    private static int functionKeyNumber(final int code) {
        return switch (code) {
            case 11 -> 1;
            case 12 -> 2;
            case 13 -> 3;
            case 14 -> 4;
            case 15 -> 5;
            case 17 -> 6;
            case 18 -> 7;
            case 19 -> 8;
            case 20 -> 9;
            case 21 -> 10;
            case 23 -> 11;
            case 24 -> 12;
            case 25 -> 13;
            case 26 -> 14;
            case 28 -> 15;
            case 29 -> 16;
            case 31 -> 17;
            case 32 -> 18;
            case 33 -> 19;
            case 34 -> 20;
            default -> 0;
        };
    }

    /**
     * Interprets an SGR mouse report {@code CSI < Cb ; Cx ; Cy M} or {@code ... m}.
     *
     * <p>{@code Cb} carries the button in its low two bits, Shift, Meta/Alt and Control in bits
     * {@code 4}, {@code 8} and {@code 16}, motion in bit {@code 32} and the wheel in bit
     * {@code 64}; the final byte {@code m} marks a release. The one-based coordinates are made
     * zero-based, with {@code 0} treated like {@code 1}. Reports that no {@link MouseEvent} can
     * represent are dropped.</p>
     *
     * @param finalByte the final byte, {@code M} or {@code m}
     * @param count     the field count returned by {@link #parseFields(int)}
     * @param out       the list the resulting events are appended to
     */
    private void sgrMouse(final int finalByte, @Range(from = 0, to = MAX_BODY + 1) final int count,
                          @NotNull final List<InputEvent> out) {
        if (count != 3 || this.fields[0] == ABSENT || this.fields[1] == ABSENT || this.fields[2] == ABSENT) {
            nonKeyOutcome(out);
            return;
        }
        final int cb = this.fields[0];
        // Buttons 8-11 set bit 128; no action of this event model represents them.
        if (cb > 255 || (cb & 128) != 0) {
            nonKeyOutcome(out);
            return;
        }
        final Modifiers modifiers = new Modifiers((cb & 4) != 0, (cb & 8) != 0, (cb & 16) != 0, false);
        final int low = cb & 3;
        final boolean motion = (cb & 32) != 0;
        final boolean release = finalByte == 'm';
        final MouseEvent.Action action;
        final MouseEvent.Button button;
        if ((cb & 64) != 0) {
            // Wheels have no release, and a wheel does not move the pointer.
            if (release || motion) {
                nonKeyOutcome(out);
                return;
            }
            action = switch (low) {
                case 0 -> MouseEvent.Action.SCROLL_UP;
                case 1 -> MouseEvent.Action.SCROLL_DOWN;
                case 2 -> MouseEvent.Action.SCROLL_LEFT;
                default -> MouseEvent.Action.SCROLL_RIGHT;
            };
            button = MouseEvent.Button.NONE;
        } else if (motion) {
            action = low == 3 ? MouseEvent.Action.MOVE : MouseEvent.Action.DRAG;
            button = mouseButton(low);
        } else if (!release) {
            if (low == 3) {
                nonKeyOutcome(out);
                return;
            }
            action = MouseEvent.Action.PRESS;
            button = mouseButton(low);
        } else {
            action = MouseEvent.Action.RELEASE;
            button = mouseButton(low);
        }
        final int x = Math.max(this.fields[1], 1) - 1;
        final int y = Math.max(this.fields[2], 1) - 1;
        nonKeyOutcome(out);
        out.add(new MouseEvent(action, button, x, y, modifiers));
    }

    /**
     * Maps the low two bits of an SGR button code to a button.
     *
     * @param low the value of {@code Cb & 3}
     * @return {@code LEFT}, {@code MIDDLE} or {@code RIGHT} for {@code 0}, {@code 1} or {@code 2};
     *         {@code NONE} otherwise
     */
    @Contract(pure = true)
    @NotNull
    private static MouseEvent.Button mouseButton(@Range(from = 0, to = 3) final int low) {
        return switch (low) {
            case 0 -> MouseEvent.Button.LEFT;
            case 1 -> MouseEvent.Button.MIDDLE;
            case 2 -> MouseEvent.Button.RIGHT;
            default -> MouseEvent.Button.NONE;
        };
    }

    /**
     * Reports a special key, with Alt added if an ESC prefix is pending.
     *
     * @param type      the key
     * @param modifiers the modifiers the sequence itself encodes
     * @param out       the list the event is appended to
     */
    private void emitSpecial(@NotNull final KeyEvent.SpecialKeyType type, @NotNull final Modifiers modifiers,
                             @NotNull final List<InputEvent> out) {
        emitKey(new KeyEvent.SpecialKey(type, modifiers), out);
    }

    /**
     * Adds the key, with Alt added if an ESC prefix is pending, and consumes the prefix.
     *
     * <p>Every key goes through here, so no path can forget the prefix.</p>
     *
     * @param key the key as the bytes after the prefix encode it
     * @param out the list the event is appended to
     */
    private void emitKey(@NotNull final KeyEvent key, @NotNull final List<InputEvent> out) {
        out.add(this.altPrefix ? withAlt(key) : key);
        this.altPrefix = false;
    }

    /**
     * Returns the same key with Alt added to its modifiers.
     *
     * @param key the key
     * @return a new key of the same kind and value whose modifiers include Alt
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    private static KeyEvent withAlt(@NotNull final KeyEvent key) {
        return switch (key) {
            case KeyEvent.CharKey(int codePoint, Modifiers modifiers) ->
                    new KeyEvent.CharKey(codePoint, modifiers.plus(Modifiers.ALT));
            case KeyEvent.SpecialKey(KeyEvent.SpecialKeyType type, Modifiers modifiers) ->
                    new KeyEvent.SpecialKey(type, modifiers.plus(Modifiers.ALT));
            case KeyEvent.FunctionKey(int number, Modifiers modifiers) ->
                    new KeyEvent.FunctionKey(number, modifiers.plus(Modifiers.ALT));
        };
    }

    /**
     * Called for every outcome that is not a key: a mouse event, a paste start or a dropped
     * sequence. An ESC prefix cannot be Alt for such an outcome, so it was a real Escape press.
     *
     * <p>A mouse event is appended by the caller after this call, so the Escape precedes it.</p>
     *
     * @param out the list the Escape key is appended to, if a prefix was pending
     */
    private void nonKeyOutcome(@NotNull final List<InputEvent> out) {
        if (this.altPrefix) {
            out.add(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.NONE));
            this.altPrefix = false;
        }
    }
}
