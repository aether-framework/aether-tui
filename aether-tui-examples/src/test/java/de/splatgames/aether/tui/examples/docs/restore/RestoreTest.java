package de.splatgames.aether.tui.examples.docs.restore;

import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.examples.docs.harness.MemoryTerminal;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RestoreTest {

    // @start region="how-the-terminal-is-restored-test"
    @Test
    void aFailureRestoresTheTerminal() {
        MemoryTerminal terminal = new MemoryTerminal(40, 5);
        terminal.type("f");
        try (terminal; EventLoop loop = EventLoop.builder(terminal).build()) {
            var thrown = assertThrows(IllegalStateException.class,
                    () -> loop.run(new FailingTasks()));
            assertEquals("task 7 has no title", thrown.getMessage());
        }
        assertFalse(terminal.isRaw());
        assertTrue(terminal.written().contains("\u001b[?1049l"));
    }
    // @end
}
