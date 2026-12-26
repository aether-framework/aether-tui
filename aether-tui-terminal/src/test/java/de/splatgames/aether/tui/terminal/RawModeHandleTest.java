package de.splatgames.aether.tui.terminal;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests the default methods of {@link RawModeHandle}, which a handle written before they existed
 * inherits.
 *
 * @author Erik Pförtner
 * @since 0.1.1
 */
class RawModeHandleTest {

    @Test
    void defaultBeforeTerminalCloseIgnoresTheAction() {
        final AtomicInteger closes = new AtomicInteger();
        final AtomicInteger runs = new AtomicInteger();
        final RawModeHandle handle = closes::incrementAndGet;
        handle.beforeTerminalClose(runs::incrementAndGet);
        handle.close();
        assertEquals(0, runs.get());
        assertEquals(1, closes.get());
    }

    @Test
    void defaultBeforeTerminalCloseRejectsNull() {
        final RawModeHandle handle = () -> { };
        assertEquals("action", assertThrows(NullPointerException.class,
                () -> handle.beforeTerminalClose(null)).getMessage());
    }
}
