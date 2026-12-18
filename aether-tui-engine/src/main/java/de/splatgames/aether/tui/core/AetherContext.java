package de.splatgames.aether.tui.core;

import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.TerminalCapabilities;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;

/**
 * The environment an application runs in - the terminal's capabilities and the theme - made
 * available to the code that runs on its behalf without passing it through every call.
 *
 * <p>The context is bound to a thread for the duration of a call with {@link #run(Runnable)} or
 * {@link #call(ScopedValue.CallableOp)}, and read anywhere inside that call with
 * {@link #current()} or {@link #find()}. The binding is a {@link ScopedValue}: it cannot be
 * changed while bound, it ends when the call returns, and nested calls may bind a different
 * context that is visible only inside them.</p>
 *
 * <h2>Where the Context Is Bound</h2>
 * <p>The {@link EventLoop} binds its context around</p>
 * <ul>
 *   <li>every {@link Program} callback - {@code init}, {@code update} and {@code render};</li>
 *   <li>the mapping functions of {@link Cmd#run}, {@link Cmd#tick} and {@link Cmd#every};</li>
 *   <li>the work of every {@link Cmd#run} command, on its background thread.</li>
 * </ul>
 *
 * <h2>Inheritance</h2>
 * <p>A binding is not inherited by threads that code starts itself, for example with
 * {@link Thread#ofVirtual()} or an executor: there {@link #current()} fails. Only threads forked
 * in a structured task scope inherit bindings. Code that hands work to its own threads captures
 * the context first and binds it again on the new thread:</p>
 * <pre>{@code
 * AetherContext context = AetherContext.current();
 * Thread.ofVirtual().start(() -> context.run(() -> export(report)));
 * }</pre>
 *
 * <h2>Accessors - Quick Reference</h2>
 * <ul>
 *   <li>{@link #current()} - the bound context, failing if there is none;</li>
 *   <li>{@link #find()} - the bound context, or empty;</li>
 *   <li>{@link #run(Runnable)}, {@link #call(ScopedValue.CallableOp)} - bind this context for one
 *       call.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable. A binding is visible only on the thread that made it.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * final class StatusLine {
 *     static void draw(ScreenBuffer screen, int row, String text, boolean failed) {
 *         AetherContext context = AetherContext.current();
 *         Theme theme = context.theme();
 *         Style style = theme.baseStyle();
 *         if (context.capabilities().colorDepth() != ColorDepth.NONE) {
 *             style = style.withForeground(failed ? theme.error() : theme.success());
 *         }
 *         screen.putString(0, row, text, style);
 *     }
 * }
 *
 * // In a test, without an event loop:
 * AetherContext context = new AetherContext(new TerminalCapabilities(ColorDepth.TRUE_COLOR), Theme.light());
 * ScreenBuffer screen = new ScreenBuffer(20, 1);
 * context.run(() -> StatusLine.draw(screen, 0, "passed", false));
 * }</pre>
 *
 * @param capabilities what the terminal supports; must not be {@code null}
 * @param theme        the colors the application draws with; must not be {@code null}
 * @author Erik Pförtner
 * @see EventLoop.Builder#theme(Theme)
 * @see TerminalCapabilities
 * @since 0.1.0
 */
public record AetherContext(@NotNull TerminalCapabilities capabilities, @NotNull Theme theme) {

    /**
     * The scoped value that carries the bound context.
     *
     * <p>It is private so that the only way to bind a context is {@link #run(Runnable)} or
     * {@link #call(ScopedValue.CallableOp)}, and the only way to read it is {@link #current()} or
     * {@link #find()}; a {@code null} context can therefore never be bound.</p>
     */
    @NotNull
    private static final ScopedValue<AetherContext> CURRENT = ScopedValue.newInstance();

    /**
     * Validates the components.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * AetherContext context = new AetherContext(terminal.capabilities(), Theme.dark());
     * }</pre>
     *
     * @param capabilities what the terminal supports; must not be {@code null}
     * @param theme        the colors the application draws with; must not be {@code null}
     * @throws NullPointerException if a component is {@code null}; the message names it
     */
    public AetherContext {
        Objects.requireNonNull(capabilities, "capabilities");
        Objects.requireNonNull(theme, "theme");
    }

    /**
     * Returns the context bound to the current thread.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public void render(ScreenBuffer screen) {
     *     Style title = AetherContext.current().theme().baseStyle().withBold(true);
     *     screen.putString(0, 0, "Settings", title);
     * }
     * }</pre>
     *
     * @return the innermost bound context; never {@code null}
     * @throws IllegalStateException if no context is bound to the current thread
     * @see #find()
     */
    @Contract(pure = true)
    @NotNull
    public static AetherContext current() {
        if (!CURRENT.isBound()) {
            throw new IllegalStateException("no AetherContext is bound to the current thread");
        }
        return CURRENT.get();
    }

    /**
     * Returns the context bound to the current thread, if any.
     *
     * <p>Never throws. Use it in code that also runs outside an event loop.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Theme theme = AetherContext.find().map(AetherContext::theme).orElseGet(Theme::dark);
     * }</pre>
     *
     * @return the innermost bound context, or an empty optional; never {@code null}
     * @see #current()
     */
    @Contract(pure = true)
    @NotNull
    public static Optional<AetherContext> find() {
        return CURRENT.isBound() ? Optional.of(CURRENT.get()) : Optional.empty();
    }

    /**
     * Runs an operation with this context bound to the current thread.
     *
     * <p>Inside the operation, {@link #current()} returns this context. Afterwards the binding
     * that was in effect before - another context or none - is visible again, also when the
     * operation throws. Threads started by the operation do not see the binding. Exceptions
     * thrown by the operation propagate unchanged.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * AetherContext light = new AetherContext(capabilities, Theme.light());
     * light.run(() -> preview.render(screen));   // preview draws with the light theme
     * }</pre>
     *
     * @param operation the operation to run; must not be {@code null}
     * @throws NullPointerException if {@code operation} is {@code null}
     */
    public void run(@NotNull final Runnable operation) {
        Objects.requireNonNull(operation, "operation");
        ScopedValue.where(CURRENT, this).run(operation);
    }

    /**
     * Calls an operation with this context bound to the current thread and returns its result.
     *
     * <p>Behaves like {@link #run(Runnable)}, but returns the operation's result and lets it throw
     * a checked exception, which propagates unchanged.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * List<String> lines = context.call(() -> Files.readAllLines(path));   // throws IOException
     * }</pre>
     *
     * @param operation the operation to call; must not be {@code null}
     * @param <T>       the result type
     * @param <X>       the type of exception the operation may throw
     * @return the operation's result; may be {@code null} if the operation returns {@code null}
     * @throws X                    if the operation throws it
     * @throws NullPointerException if {@code operation} is {@code null}
     */
    @Nullable
    public <T, X extends Throwable> T call(@NotNull final ScopedValue.CallableOp<? extends T, X> operation)
            throws X {
        Objects.requireNonNull(operation, "operation");
        return ScopedValue.where(CURRENT, this).call(operation);
    }
}
