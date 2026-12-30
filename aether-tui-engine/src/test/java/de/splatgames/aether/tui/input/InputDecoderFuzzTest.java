package de.splatgames.aether.tui.input;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Fuzz tests of {@link InputDecoder}: arbitrary bytes in arbitrary pieces with arbitrary pauses
 * never make it throw or break its timing contract, the split of a stream does not change its
 * events, and paste content is never decoded as keys.
 *
 * @author Erik Pförtner
 * @since 0.1.1
 */
class InputDecoderFuzzTest {

    private static final long MS = 1_000_000L;

    @NotNull
    private static final byte[] START = {0x1B, '[', '2', '0', '0', '~'};

    @NotNull
    private static final byte[] END_MARKER = {0x1B, '[', '2', '0', '1', '~'};

    /** The keys that bytes of the start marker can become when a pause follows them. */
    @NotNull
    private static final List<InputEvent> MARKER_KEYS = List.of(
            new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.NONE),
            new KeyEvent.CharKey('[', Modifiers.ALT), new KeyEvent.CharKey('[', Modifiers.NONE),
            new KeyEvent.CharKey('2', Modifiers.NONE), new KeyEvent.CharKey('0', Modifiers.NONE));

    @FuzzTest(maxDuration = "30s")
    void anyInputKeepsTheTimingContract(@NotNull final FuzzedDataProvider data) {
        final long[] clock = {data.consumeLong()};
        final InputDecoder decoder = new InputDecoder(Duration.ofMillis(50), () -> clock[0]);
        while (data.remainingBytes() > 0) {
            final byte[] piece = data.consumeBytes(data.consumeInt(0, 64));
            final List<InputEvent> events = decoder.feed(piece, 0, piece.length);
            assertThrows(UnsupportedOperationException.class, () -> events.add(new PasteEvent("")));
            clock[0] += data.consumeLong(0, 20_000) * MS;
            final Optional<Duration> wait = decoder.timeUntilTimeout();
            wait.ifPresent(remaining -> assertTrue(!remaining.isNegative()
                    && remaining.compareTo(InputDecoder.PASTE_TIMEOUT) <= 0, remaining.toString()));
            if (data.consumeBoolean()) {
                decoder.checkTimeout();
            }
        }
        // Far in the future every timeout has passed: one call resolves whatever is pending, and
        // nothing is pending afterwards.
        clock[0] += Duration.ofMinutes(1).toNanos();
        decoder.checkTimeout();
        assertEquals(Optional.empty(), decoder.timeUntilTimeout());
    }

    @FuzzTest(maxDuration = "30s")
    void splittingAStreamDoesNotChangeItsEvents(@NotNull final FuzzedDataProvider data) {
        final int[] cuts = new int[data.consumeInt(0, 16)];
        for (int i = 0; i < cuts.length; i++) {
            cuts[i] = data.consumeInt(0, 64);
        }
        final byte[] stream = data.consumeRemainingAsBytes();
        final List<InputEvent> whole = new InputDecoder(Duration.ofMillis(50), () -> 0L)
                .feed(stream, 0, stream.length);
        final InputDecoder pieces = new InputDecoder(Duration.ofMillis(50), () -> 0L);
        final List<InputEvent> split = new ArrayList<>();
        int position = 0;
        for (final int cut : cuts) {
            final int length = Math.min(cut, stream.length - position);
            split.addAll(pieces.feed(stream, position, length));
            position += length;
        }
        split.addAll(pieces.feed(stream, position, stream.length - position));
        assertEquals(whole, split);
    }

    @FuzzTest(maxDuration = "30s")
    void pasteContentIsNeverDecodedAsKeys(@NotNull final FuzzedDataProvider data) {
        final byte[] content = removeEndMarkers(data.consumeBytes(data.consumeInt(0, 4096)));
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(START);
        out.writeBytes(content);
        out.writeBytes(END_MARKER);
        final byte[] stream = out.toByteArray();
        final long[] clock = {0L};
        final InputDecoder decoder = new InputDecoder(Duration.ofMillis(50), () -> clock[0]);
        final List<InputEvent> events = new ArrayList<>();
        int position = 0;
        int markerPauses = 0;
        while (position < stream.length) {
            final int length = Math.min(stream.length - position, data.consumeInt(1, 64));
            events.addAll(decoder.feed(stream, position, length));
            position += length;
            if (position >= START.length || markerPauses < 2) {
                markerPauses += position < START.length ? 1 : 0;
                clock[0] += data.consumeLong(0, 9_999) * MS;
                events.addAll(decoder.checkTimeout());
            }
        }
        // A pause inside the start marker turns the bytes before it into keys; with at most two
        // pauses there, the content stays one paste whatever the pauses below the paste timeout.
        final List<InputEvent> markerKeys = events.subList(0, events.size() - 1);
        assertTrue(markerKeys.size() <= 5, markerKeys.toString());
        for (final InputEvent key : markerKeys) {
            assertTrue(MARKER_KEYS.contains(key), markerKeys.toString());
        }
        assertEquals(new PasteEvent(Utf8Decoder.decode(content, 0, content.length)), events.getLast());
    }

    /**
     * Removes every end marker from fuzzed paste content, repeatedly, because removing one can
     * join its neighbors into a new one.
     */
    @NotNull
    private static byte[] removeEndMarkers(@NotNull final byte[] content) {
        byte[] current = content;
        while (true) {
            final int at = indexOfEndMarker(current);
            if (at < 0) {
                return current;
            }
            final byte[] shorter = new byte[current.length - END_MARKER.length];
            System.arraycopy(current, 0, shorter, 0, at);
            System.arraycopy(current, at + END_MARKER.length, shorter, at, current.length - at - END_MARKER.length);
            current = shorter;
        }
    }

    private static int indexOfEndMarker(@NotNull final byte[] haystack) {
        outer:
        for (int i = 0; i + END_MARKER.length <= haystack.length; i++) {
            for (int j = 0; j < END_MARKER.length; j++) {
                if (haystack[i + j] != END_MARKER[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }
}
