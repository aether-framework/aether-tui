package de.splatgames.aether.tui.terminal.internal;

import de.splatgames.aether.tui.terminal.internal.TerminalProviders.Platform;
import de.splatgames.aether.tui.terminal.internal.posix.DarwinTermios;
import de.splatgames.aether.tui.terminal.internal.posix.LinuxTermios;
import org.jetbrains.annotations.ApiStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests the platform mapping of {@link TerminalProviders#platformOf(String, String)}: the supported
 * Linux and macOS architectures, Windows on {@code amd64}, unsupported architectures and operating
 * systems, the exact matching of the property values, the choice of POSIX ABI, and the {@code null}
 * checks.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
class TerminalProvidersTest {

    @Test
    void linuxAmd64Supported() {
        assertEquals(Platform.LINUX, TerminalProviders.platformOf("Linux", "amd64"));
    }

    @Test
    void linuxAarch64Supported() {
        assertEquals(Platform.LINUX, TerminalProviders.platformOf("Linux", "aarch64"));
    }

    @Test
    void linuxPpc64leUnsupported() {
        assertEquals(Platform.UNSUPPORTED, TerminalProviders.platformOf("Linux", "ppc64le"));
        assertEquals(Platform.UNSUPPORTED, TerminalProviders.platformOf("Linux", "x86"));
    }

    @Test
    void linuxX8664NameUnsupported() {
        assertEquals(Platform.UNSUPPORTED, TerminalProviders.platformOf("Linux", "x86_64"));
    }

    @Test
    void macOsAarch64Supported() {
        assertEquals(Platform.MACOS, TerminalProviders.platformOf("Mac OS X", "aarch64"));
    }

    @Test
    void macOsX8664Supported() {
        assertEquals(Platform.MACOS, TerminalProviders.platformOf("Mac OS X", "x86_64"));
    }

    @Test
    void macOsOtherArchitecturesUnsupported() {
        assertEquals(Platform.UNSUPPORTED, TerminalProviders.platformOf("Mac OS X", "amd64"));
        assertEquals(Platform.UNSUPPORTED, TerminalProviders.platformOf("Mac OS X", "ppc"));
    }

    @Test
    void macOsNameIsMatchedExactly() {
        assertEquals(Platform.UNSUPPORTED, TerminalProviders.platformOf("mac os x", "aarch64"));
        assertEquals(Platform.UNSUPPORTED, TerminalProviders.platformOf("Darwin", "aarch64"));
        assertEquals(Platform.UNSUPPORTED, TerminalProviders.platformOf("Mac OS X ", "aarch64"));
    }

    @Test
    void windowsAmd64Supported() {
        assertEquals(Platform.WINDOWS, TerminalProviders.platformOf("Windows 10", "amd64"));
        assertEquals(Platform.WINDOWS, TerminalProviders.platformOf("Windows 11", "amd64"));
        assertEquals(Platform.WINDOWS, TerminalProviders.platformOf("Windows Server 2022", "amd64"));
        assertEquals(Platform.WINDOWS, TerminalProviders.platformOf("Windows NT (unknown)", "amd64"));
    }

    @Test
    void windowsOtherArchitecturesUnsupported() {
        assertEquals(Platform.UNSUPPORTED, TerminalProviders.platformOf("Windows 11", "aarch64"));
        assertEquals(Platform.UNSUPPORTED, TerminalProviders.platformOf("Windows 10", "x86"));
    }

    @Test
    void windowsNameCaseAndPrefix() {
        assertEquals(Platform.UNSUPPORTED, TerminalProviders.platformOf("windows 11", "amd64"));
        assertEquals(Platform.UNSUPPORTED, TerminalProviders.platformOf("WindowsCE", "amd64"));
        assertEquals(Platform.UNSUPPORTED, TerminalProviders.platformOf("Windows", "amd64"));
    }

    @Test
    void nullArgumentsThrowNpe() {
        assertEquals("osName",
                assertThrows(NullPointerException.class, () -> TerminalProviders.platformOf(null, "amd64"))
                        .getMessage());
        assertEquals("osArch",
                assertThrows(NullPointerException.class, () -> TerminalProviders.platformOf("Linux", null))
                        .getMessage());
    }

    @Test
    void macosResolvesToDarwinAbiNotLinuxAbi() {
        assertSame(DarwinTermios.INSTANCE, TerminalProviders.posixAbiFor(Platform.MACOS));
    }

    @Test
    void linuxResolvesToLinuxAbiNotDarwinAbi() {
        assertSame(LinuxTermios.INSTANCE, TerminalProviders.posixAbiFor(Platform.LINUX));
    }

    @Test
    void unsupportedPlatformHasNoPosixAbi() {
        assertEquals("platform has no POSIX ABI: UNSUPPORTED",
                assertThrows(IllegalArgumentException.class, () -> TerminalProviders.posixAbiFor(Platform.UNSUPPORTED))
                        .getMessage());
    }

    @Test
    void windowsHasNoPosixAbi() {
        assertEquals("platform has no POSIX ABI: WINDOWS",
                assertThrows(IllegalArgumentException.class, () -> TerminalProviders.posixAbiFor(Platform.WINDOWS))
                        .getMessage());
    }

    @Test
    void nullPlatformThrowsNpe() {
        assertEquals("platform",
                assertThrows(NullPointerException.class, () -> TerminalProviders.posixAbiFor(null)).getMessage());
    }
}
