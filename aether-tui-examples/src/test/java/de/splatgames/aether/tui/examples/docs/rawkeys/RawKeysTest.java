package de.splatgames.aether.tui.examples.docs.rawkeys;

import de.splatgames.aether.tui.examples.docs.harness.MemoryTerminal;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RawKeysTest {

    @Test
    void waitsForAnAnswer() throws IOException {
        try (MemoryTerminal terminal = new MemoryTerminal(40, 5)) {
            // An arrow key is several bytes, and x is no answer.
            terminal.type("\u001b[A");
            terminal.type("x");
            terminal.type("y");
            assertTrue(Confirm.confirm(terminal));
            terminal.type("\u0003");
            assertFalse(Confirm.confirm(terminal));
            terminal.endInput();
            assertFalse(Confirm.confirm(terminal));
            assertFalse(terminal.isRaw());
        }
    }

    @Test
    @Timeout(60)
    void namesTheKeys() throws IOException, InterruptedException {
        try (MemoryTerminal terminal = new MemoryTerminal(40, 5)) {
            terminal.type("\u001b[A");
            terminal.type("a");
            terminal.type("\r");
            terminal.type("\u001b");
            Thread typist = Thread.ofVirtual().start(() -> {
                while (!terminal.written().contains("ESCAPE")) {
                    Thread.onSpinWait();
                }
                terminal.type("q");
            });
            ShowKeys.showKeys(terminal);
            typist.join();
            assertEquals(Screens.expected("rawkeys/keys.txt"), terminal.written().replace("\r\n", "\n"));
        }
    }
}
