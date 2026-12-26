package de.splatgames.aether.tui.terminal.internal;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Runs the action that {@code Terminal.close()} runs before it closes an open raw-mode handle,
 * shared by the terminal backends.
 *
 * <p>The close goes on after a failing action, so {@link #run(Runnable)} holds the failure back
 * and {@link #rethrow(Throwable)} throws it once the terminal is closed.</p>
 *
 * @author Erik Pförtner
 * @see de.splatgames.aether.tui.terminal.RawModeHandle#beforeTerminalClose(Runnable)
 * @since 0.1.1
 */
@ApiStatus.Internal
public final class CloseActions {

    /**
     * Not instantiated: a holder of static methods.
     */
    private CloseActions() {
    }

    /**
     * Runs the action and returns what it threw.
     *
     * @param action the action to run; must not be {@code null}
     * @return the {@link RuntimeException} or {@link Error} the action threw, or {@code null} if it
     *         completed normally
     */
    @Nullable
    public static Throwable run(@NotNull final Runnable action) {
        try {
            action.run();
            return null;
        } catch (RuntimeException | Error failure) {
            return failure;
        }
    }

    /**
     * Throws a failure returned by {@link #run(Runnable)}, if there is one.
     *
     * @param failure a {@link RuntimeException}, an {@link Error}, or {@code null}
     * @throws RuntimeException if {@code failure} is one
     * @throws Error            if {@code failure} is one
     */
    public static void rethrow(@Nullable final Throwable failure) {
        if (failure instanceof RuntimeException runtime) {
            throw runtime;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }
}
