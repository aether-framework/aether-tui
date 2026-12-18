package de.splatgames.aether.tui.terminal.internal.posix;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;

import static java.lang.foreign.ValueLayout.JAVA_SHORT_UNALIGNED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Tests of {@link LibC}: that the downcalls are linked with the right signatures, return the raw C
 * result and capture {@code errno}, and that {@link LibC#failure(String, int, int)} formats its
 * message.
 *
 * <p>The native tests run against {@code /dev/null} and a {@link PseudoTerminal} and skip
 * themselves where the pseudo terminal helpers are not supported.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
class LibCTest {

    @NotNull
    private static LibC linkedLibC() {
        assumeTrue(PseudoTerminal.supported());
        return new LibC(LinuxTermios.INSTANCE);
    }

    @Test
    void isattyOnDevNullReturnsZeroWithEnotty() throws IOException {
        final LibC libc = linkedLibC();
        final int fd = PseudoTerminal.openDevNull();
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = libc.allocateCallState(arena);
            assertEquals(0, libc.isatty(state, fd));
            assertEquals(25, LibC.errno(state));
        } finally {
            PseudoTerminal.closeFd(fd);
        }
    }

    @Test
    void isattyOnPtySlaveReturnsOne() throws IOException {
        final LibC libc = linkedLibC();
        try (PseudoTerminal pty = PseudoTerminal.open(24, 80); Arena arena = Arena.ofConfined()) {
            assertEquals(1, libc.isatty(libc.allocateCallState(arena), pty.slaveFd()));
        }
    }

    @Test
    void tcgetattrOnDevNullFailsWithEnotty() throws IOException {
        final LibC libc = linkedLibC();
        final int fd = PseudoTerminal.openDevNull();
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = libc.allocateCallState(arena);
            final MemorySegment termios = arena.allocate(LinuxTermios.INSTANCE.termiosLayout());
            assertEquals(-1, libc.tcgetattr(state, fd, termios));
            assertEquals(25, LibC.errno(state));
        } finally {
            PseudoTerminal.closeFd(fd);
        }
    }

    @Test
    void ioctlWinsizeOnPtySlave() throws IOException {
        final LibC libc = linkedLibC();
        try (PseudoTerminal pty = PseudoTerminal.open(33, 101); Arena arena = Arena.ofConfined()) {
            final MemorySegment state = libc.allocateCallState(arena);
            final MemorySegment winsize = arena.allocate(LinuxTermios.INSTANCE.winsizeLayout());
            assertEquals(0, libc.ioctl(state, pty.slaveFd(), 0x5413L, winsize));
            assertEquals(33, winsize.get(JAVA_SHORT_UNALIGNED, 0));
            assertEquals(101, winsize.get(JAVA_SHORT_UNALIGNED, 2));
        }
    }

    @Test
    void failureMessageNamesCallFdAndErrno() {
        assertEquals("tcsetattr failed on file descriptor 3 (errno 5)", LibC.failure("tcsetattr", 3, 5).getMessage());
    }
}
