package de.splatgames.aether.tui.examples.docs.remote;

import de.splatgames.aether.tui.input.InputDecoder;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class RemoteTasksTest {

    private static final KeyEvent DOWN = new KeyEvent.SpecialKey(SpecialKeyType.DOWN, Modifiers.NONE);

    @Test
    void waitsLongerOverSsh() {
        Map<String, String> remote = Map.of("SSH_CONNECTION", "192.0.2.1 50000 192.0.2.2 22");
        assertEquals(Duration.ofMillis(200), RemoteTasks.escapeTimeout(remote));
        assertEquals(InputDecoder.DEFAULT_ESCAPE_TIMEOUT, RemoteTasks.escapeTimeout(Map.of()));
    }

    @Test
    void anArrowKeyInTwoPiecesStaysOneKey() {
        assertEquals(List.of(DOWN), downInTwoPieces(Duration.ofMillis(200)));
        assertEquals(List.of(new KeyEvent.SpecialKey(SpecialKeyType.ESCAPE, Modifiers.NONE),
                new KeyEvent.CharKey('[', Modifiers.NONE), new KeyEvent.CharKey('B', Modifiers.NONE)),
                downInTwoPieces(Duration.ofMillis(50)));
    }

    /** The second piece comes 100 milliseconds after the first. */
    private static List<InputEvent> downInTwoPieces(Duration timeout) {
        AtomicLong now = new AtomicLong();
        InputDecoder decoder = new InputDecoder(timeout, now::get);
        List<InputEvent> events = new ArrayList<>(decoder.feed(new byte[] {0x1b}, 0, 1));
        now.addAndGet(Duration.ofMillis(100).toNanos());
        events.addAll(decoder.checkTimeout());
        events.addAll(decoder.feed(new byte[] {'[', 'B'}, 0, 2));
        return events;
    }
}
