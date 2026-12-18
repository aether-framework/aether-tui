package de.splatgames.aether.tui.terminal.internal.windows;

import org.jetbrains.annotations.ApiStatus;
import org.junit.jupiter.api.Test;

import java.lang.foreign.MemorySegment;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests of the {@link WindowsTerminalProvider} argument checks that run before any native binding is
 * needed, so they run on every operating system.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
class WindowsTerminalProviderArgumentsTest {

    @Test
    void openRejectsNullKernel32() {
        assertEquals("kernel32", assertThrows(NullPointerException.class,
                () -> WindowsTerminalProvider.open(null, MemorySegment.NULL, MemorySegment.NULL, Map.of()))
                .getMessage());
    }

    @Test
    void openStandardHandlesRejectsNullEnvironment() {
        assertEquals("environment", assertThrows(NullPointerException.class,
                () -> WindowsTerminalProvider.openStandardHandles(null)).getMessage());
    }
}
