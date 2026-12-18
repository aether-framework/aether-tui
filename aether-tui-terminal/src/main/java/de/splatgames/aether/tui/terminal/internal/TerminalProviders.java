package de.splatgames.aether.tui.terminal.internal;

import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.terminal.internal.posix.DarwinTermios;
import de.splatgames.aether.tui.terminal.internal.posix.LinuxTermios;
import de.splatgames.aether.tui.terminal.internal.posix.PosixAbi;
import de.splatgames.aether.tui.terminal.internal.posix.PosixTerminalProvider;
import de.splatgames.aether.tui.terminal.internal.windows.WindowsTerminalProvider;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.VisibleForTesting;

import java.io.IOException;
import java.util.Objects;

/**
 * Chooses and opens the terminal backend for the running platform.
 *
 * <p>Selection lives here rather than in {@link Terminal#open()} so that adding a platform means
 * adding a branch to {@link Platform} and to {@link #openSystemTerminal()} without touching the
 * public types. The choice is a plain switch over {@code os.name} and {@code os.arch}: no service
 * loading, no reflection, and every native binding reachable from here is known at build
 * time.</p>
 *
 * <p>On Linux, only architectures whose C library and kernel use the generic Linux terminal ABI
 * are accepted. Linux on alpha, powerpc, sparc and mips uses different termios layouts and
 * constants and is therefore reported as unsupported. macOS on both of its architectures uses the
 * one Darwin terminal ABI. Windows uses the console API instead of a POSIX ABI and is supported on
 * {@code amd64} only.</p>
 *
 * <h2>Platform Selection - Quick Reference</h2>
 * <ul>
 *   <li>{@code os.name} {@code "Linux"} with {@code os.arch} {@code "amd64"} or {@code "aarch64"} -
 *       the POSIX backend on standard input and standard output;</li>
 *   <li>{@code os.name} {@code "Mac OS X"} with {@code os.arch} {@code "aarch64"} or
 *       {@code "x86_64"} - the POSIX backend with the Darwin ABI on standard input and standard
 *       output;</li>
 *   <li>{@code os.name} starting with {@code "Windows "} and {@code os.arch} {@code "amd64"} - the
 *       Windows console backend on the standard console handles;</li>
 *   <li>anything else - {@link UnsupportedOperationException}.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>The class has no state. {@link #openSystemTerminal()} reads system properties and the
 * environment at the moment it is called and may be called from any thread.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * // what Terminal.open() does
 * try (Terminal terminal = TerminalProviders.openSystemTerminal()) {
 *     TerminalSize size = terminal.size();
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Terminal#open()
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class TerminalProviders {

    /**
     * Prevents instantiation: this class only holds static selection logic and has no state an
     * instance could carry.
     */
    private TerminalProviders() {
    }

    /**
     * Opens the terminal on standard input (file descriptor 0) and standard output (file
     * descriptor 1), or the standard console handles on Windows, for the running platform.
     *
     * <p>The platform is decided from the {@code os.name} and {@code os.arch} system properties
     * read at the moment of the call, and the capabilities from {@link System#getenv()}. This is
     * the implementation behind {@link Terminal#open()}; application code calls that instead.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * try (Terminal terminal = TerminalProviders.openSystemTerminal()) {
     *     ColorDepth depth = terminal.capabilities().colorDepth();
     * } catch (UnsupportedOperationException unsupported) {
     *     System.err.println(unsupported.getMessage());
     * }
     * }</pre>
     *
     * @return the opened terminal; never {@code null}
     * @throws IOException                   if either file descriptor is not a terminal
     * @throws UnsupportedOperationException if the platform is not supported; the message contains
     *                                       {@code os.name} and {@code os.arch}
     * @throws IllegalCallerException        if native access is denied
     */
    @Contract("-> new")
    @NotNull
    public static Terminal openSystemTerminal() throws IOException {
        final String osName = System.getProperty("os.name");
        final String osArch = System.getProperty("os.arch");
        return switch (platformOf(osName, osArch)) {
            case LINUX -> PosixTerminalProvider.open(posixAbiFor(Platform.LINUX), 0, 1, System.getenv());
            case MACOS -> PosixTerminalProvider.open(posixAbiFor(Platform.MACOS), 0, 1, System.getenv());
            case WINDOWS -> WindowsTerminalProvider.openStandardHandles(System.getenv());
            case UNSUPPORTED -> throw new UnsupportedOperationException(
                    "no terminal backend for os.name=" + osName + ", os.arch=" + osArch);
        };
    }

    /**
     * Maps a platform that uses the shared POSIX backend to the {@link PosixAbi} implementation of
     * its C library.
     *
     * <p>The mapping is a separate step from {@link #openSystemTerminal()} so that the choice of ABI
     * can be pinned in a test without opening a terminal: a test can assert that {@link
     * Platform#MACOS} resolves to {@link DarwinTermios#INSTANCE} and not {@link
     * LinuxTermios#INSTANCE}, or the other way around, independently of whether standard input
     * happens to be a terminal on the machine the test runs on.</p>
     *
     * @param platform the platform to resolve; must be {@link Platform#LINUX} or
     *                 {@link Platform#MACOS}; must not be {@code null}
     * @return {@link LinuxTermios#INSTANCE} for {@link Platform#LINUX}, {@link DarwinTermios#INSTANCE}
     *         for {@link Platform#MACOS}
     * @throws NullPointerException     if {@code platform} is {@code null}
     * @throws IllegalArgumentException if {@code platform} is {@link Platform#WINDOWS} or
     *                                  {@link Platform#UNSUPPORTED}, neither of which has a POSIX ABI
     */
    @VisibleForTesting
    @Contract(pure = true)
    @NotNull
    static PosixAbi posixAbiFor(@NotNull final Platform platform) {
        Objects.requireNonNull(platform, "platform");
        return switch (platform) {
            case LINUX -> LinuxTermios.INSTANCE;
            case MACOS -> DarwinTermios.INSTANCE;
            case WINDOWS, UNSUPPORTED -> throw new IllegalArgumentException("platform has no POSIX ABI: " + platform);
        };
    }

    /**
     * Maps the {@code os.name} and {@code os.arch} system property values to a platform.
     *
     * @param osName the value of {@code os.name}; must not be {@code null}
     * @param osArch the value of {@code os.arch}; must not be {@code null}
     * @return {@link Platform#LINUX} for Linux on {@code amd64} or {@code aarch64},
     *         {@link Platform#MACOS} for {@code Mac OS X} on {@code aarch64} or {@code x86_64},
     *         {@link Platform#WINDOWS} for an {@code os.name} starting with {@code "Windows "} on
     *         {@code amd64}, otherwise {@link Platform#UNSUPPORTED}
     * @throws NullPointerException if either argument is {@code null}; the message is the name of
     *                              the parameter
     */
    @VisibleForTesting
    @Contract(pure = true)
    @NotNull
    static Platform platformOf(@NotNull final String osName, @NotNull final String osArch) {
        Objects.requireNonNull(osName, "osName");
        Objects.requireNonNull(osArch, "osArch");
        if (osName.equals("Linux") && (osArch.equals("amd64") || osArch.equals("aarch64"))) {
            return Platform.LINUX;
        }
        if (osName.equals("Mac OS X") && (osArch.equals("aarch64") || osArch.equals("x86_64"))) {
            return Platform.MACOS;
        }
        if (osName.startsWith("Windows ") && osArch.equals("amd64")) {
            return Platform.WINDOWS;
        }
        return Platform.UNSUPPORTED;
    }

    /**
     * The platforms {@link #platformOf(String, String)} distinguishes.
     *
     * <p>The enum is a separate step between the raw property values and the backend so that the
     * mapping can be tested without opening a terminal; {@link #openSystemTerminal()} switches over
     * it exhaustively, so a new constant cannot be added without deciding how to open it.</p>
     */
    @ApiStatus.Internal
    @VisibleForTesting
    enum Platform {
        /** Linux with the generic terminal ABI on {@code amd64} or {@code aarch64}. */
        LINUX,
        /** macOS ({@code os.name} {@code Mac OS X}) on {@code aarch64} or {@code x86_64}. */
        MACOS,
        /** Windows with {@code os.arch} {@code amd64}. */
        WINDOWS,
        /** Any other combination of operating system and architecture; there is no backend for it. */
        UNSUPPORTED
    }
}
