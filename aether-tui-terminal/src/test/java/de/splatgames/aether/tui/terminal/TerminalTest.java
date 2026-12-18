package de.splatgames.aether.tui.terminal;

import de.splatgames.aether.tui.terminal.internal.posix.LibC;
import de.splatgames.aether.tui.terminal.internal.posix.LinuxTermios;
import de.splatgames.aether.tui.terminal.internal.posix.PseudoTerminal;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.foreign.Arena;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Tests {@link Terminal#open()} in the situation a test run can reproduce without a real
 * terminal: standard input that is not a terminal.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class TerminalTest {

    @Test
    void openFailsWithIOExceptionWhenStdinIsNotATerminal() {
        assumeTrue(PseudoTerminal.supported());
        try (Arena arena = Arena.ofConfined()) {
            final LibC libc = new LibC(LinuxTermios.INSTANCE);
            assumeTrue(libc.isatty(libc.allocateCallState(arena), 0) != 1, "standard input is a terminal");
        }

        final IOException e = assertThrows(IOException.class, Terminal::open);
        assertEquals("file descriptor 0 is not a terminal (errno 25)", e.getMessage());
    }
}
