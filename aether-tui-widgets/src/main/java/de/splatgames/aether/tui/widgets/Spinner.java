package de.splatgames.aether.tui.widgets;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Color;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.TextWidth;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.widgets.internal.GraphemeLine;
import org.jetbrains.annotations.CheckReturnValue;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NonBlocking;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * An animated activity indicator: one frame of a frame set, advanced by tick messages the spinner
 * schedules for itself, with an optional smooth blend from one style to another.
 *
 * <p>A {@code Spinner} is a mutable component a view keeps in a field. It starts no thread and never
 * blocks: {@link #start()} returns a {@link Cmd#every(Duration, java.util.function.Function) Cmd.every}
 * timer command, the event loop delivers the tick message it produces, the view forwards that message
 * to {@link #handle(Msg)}, and {@code handle} advances the frame and returns the command for the next
 * tick. The animation runs exactly as long as this chain of commands is kept alive, and ends when the
 * spinner stops re-issuing it. The spinner does not take keyboard input and is never focused.</p>
 *
 * <h2>Frame Sets</h2>
 * <p>A {@link Frames} value holds the frames shown in turn and the interval between two frames. Three
 * sets are built in:</p>
 * <ul>
 *   <li>{@link Frames#DOTS} - ten braille dots circling, every 80 ms, one column wide; the default;</li>
 *   <li>{@link Frames#LINE} - {@code - \ | /}, every 130 ms, one column wide, plain ASCII for any
 *       font;</li>
 *   <li>{@link Frames#ELLIPSIS} - {@code ".  "}, {@code ".. "}, {@code "..."}, {@code "   "}, every
 *       400 ms, three columns wide.</li>
 * </ul>
 * <p>{@link Frames#width()} is the number of columns a region needs so that no frame is clipped.</p>
 *
 * <h2>Lifecycle</h2>
 * <table class="striped">
 *   <caption>The lifecycle methods and what they return</caption>
 *   <thead>
 *     <tr><th scope="col">Method</th><th scope="col">Effect</th><th scope="col">Returns</th></tr>
 *   </thead>
 *   <tbody>
 *     <tr><td>{@link #start()}</td><td>marks the spinner running; replaces any live tick chain</td>
 *         <td>the first tick, or {@link Cmd#none()} while suspended</td></tr>
 *     <tr><td>{@link #stop()}</td><td>marks the spinner stopped; finishes a running transition; keeps
 *         a suspension</td><td>nothing</td></tr>
 *     <tr><td>{@link #suspend()}</td><td>pauses the animation; finishes a running transition</td>
 *         <td>nothing</td></tr>
 *     <tr><td>{@link #resume()}</td><td>ends the pause</td>
 *         <td>the next tick if running, else {@link Cmd#none()}</td></tr>
 *     <tr><td>{@link #handle(Msg)}</td><td>advances one frame for its own current tick</td>
 *         <td>the next tick inside a {@link DispatchResult.Consumed}</td></tr>
 *   </tbody>
 * </table>
 * <p>Running and suspended are independent: {@link #isRunning()} is what the owner wants,
 * {@link #isSuspended()} whether the owner's view is covered, and the spinner animates only while
 * running and not suspended ({@link #isAnimating()}). A stopped spinner keeps its frame and style,
 * and {@code start()} continues from that frame. Only {@link #suspend()} and {@link #resume()} change
 * the suspension, so a spinner stopped and started again while its view is covered stays paused until
 * the view is uncovered. A view may be exited while it is still covered and then never receives
 * {@code onResume}; its {@code onExit} therefore calls {@code resume()} after {@code stop()}, which
 * ends the suspension and, the spinner being stopped, schedules nothing - otherwise the
 * {@code start()} of the view's next stay would wait for a resume that never comes.</p>
 *
 * <h2>Returned Commands Must Be Returned</h2>
 * <p>The commands of {@link #start()}, {@link #resume()} and {@link #handle(Msg)} are the animation.
 * A view must return them to the view stack - from the lifecycle callback or as its dispatch result.
 * A dropped command ends the chain: the spinner then stands still although {@link #isRunning()} is
 * still {@code true}. Calling {@code start()} again at any time creates a fresh chain.</p>
 *
 * <h2>Stale Ticks</h2>
 * <p>A timer that is already waiting cannot be canceled. Instead every tick message carries the
 * identity of the chain that issued it, and {@link #stop()}, {@link #suspend()}, {@link #resume()},
 * {@link #start()} and every accepted tick begin a new chain. A tick of an earlier chain that still
 * arrives - after a stop, or a second delivery of the same tick - is consumed without any effect and
 * nothing is scheduled after it. So after {@code stop()} every pending tick is swallowed once and
 * nothing follows, and calling {@code start()} twice never makes the spinner turn twice as fast. A
 * tick of another spinner is ignored, so the view stack passes it on to the view that owns it.</p>
 *
 * <h2>Wiring It Into a View</h2>
 * <pre>{@code
 * final class DownloadView implements View {
 *     private final Spinner spinner = new Spinner(Spinner.Frames.DOTS);
 *
 *     @Override public Cmd onEnter(ViewContext context) { return spinner.start(); }
 *     @Override public Cmd onSuspend() { spinner.suspend(); return Cmd.none(); }
 *     @Override public Cmd onResume() { return spinner.resume(); }
 *     @Override public Cmd onExit() { spinner.stop(); return spinner.resume(); }   // Cmd.none()
 *
 *     @Override
 *     public DispatchResult handle(Msg msg) {
 *         return spinner.handle(msg);          // its own ticks; everything else is ignored
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         Theme theme = AetherContext.current().theme();
 *         if (screen.height() > 0) {
 *             spinner.render(screen, new Region(0, 0, spinner.frames().width(), 1), theme);
 *             screen.putString(spinner.frames().width() + 1, 0, "Downloading", theme.baseStyle());
 *         }
 *     }
 * }
 * }</pre>
 * <p>The view stack offers tick messages to every view, covered ones included. A view that does not
 * call {@link #suspend()} from {@code onSuspend} therefore keeps its spinner turning while another
 * view covers it; suspending pauses it without wasted frames, and {@code onResume} picks the
 * animation up again.</p>
 *
 * <h2>Wiring It Into a TeaView</h2>
 * <p>A {@link de.splatgames.aether.tui.view.TeaView} keeps the spinner beside its model and offers
 * every message to the spinner first:</p>
 * <pre>{@code
 * final class Upload implements TeaView<Integer, UploadMsg> {
 *     private final Spinner spinner = new Spinner();
 *
 *     @Override
 *     public Next<Integer> init(ViewContext context) {
 *         return Next.of(0, spinner.start());
 *     }
 *
 *     @Override
 *     public Route<UploadMsg> route(Integer percent, Msg msg) {
 *         DispatchResult spun = spinner.handle(msg);
 *         if (spun.isConsumed()) {
 *             return Route.from(spun);
 *         }
 *         return msg instanceof UploadMsg own ? Route.update(own) : Route.ignore();
 *     }
 *
 *     @Override
 *     public Next<Integer> onSuspend(Integer percent) {
 *         spinner.suspend();
 *         return Next.of(percent);
 *     }
 *
 *     @Override
 *     public Next<Integer> onResume(Integer percent) {
 *         return Next.of(percent, spinner.resume());
 *     }
 *
 *     @Override
 *     public Cmd onExit(Integer percent) {
 *         spinner.stop();
 *         return spinner.resume();   // ends a suspension; stopped, so it is Cmd.none()
 *     }
 *
 *     // update and render as usual; render calls spinner.render(...)
 * }
 * }</pre>
 * <p>The host of a TeaView drops the results of a stay that has ended, so a spinner whose view was
 * closed loses its chain; the {@code start()} in the next {@code init} creates a new one. As with a
 * plain {@link de.splatgames.aether.tui.view.View}, {@code onExit} must call {@link #stop()} and then
 * {@link #resume()}: a host closed while covered never receives {@code onResume}, and a suspension left
 * over from that stay would make the {@code start()} in the next {@code init} return
 * {@link Cmd#none()}.</p>
 *
 * <h2>Style Transitions</h2>
 * <p>Without an explicit style the spinner is drawn in the theme's accent color on the theme's
 * background. {@link #setStyle(Style)} changes the style at once; {@link #transitionTo(Style, Duration)}
 * blends the foreground and background colors from the style currently shown to the target over a
 * duration, in the same ticks that advance the frames:</p>
 * <ul>
 *   <li>the blend is anchored on the first tick after the request, which counts as one interval of
 *       progress, because the request happened somewhere in the interval before it; until that tick the
 *       start style is shown unchanged;</li>
 *   <li>a new transition requested while one runs starts from the style shown at that moment; if the
 *       running one started at the theme default, which the spinner only knows while rendering, it
 *       starts from whichever end is nearer;</li>
 *   <li>colors blend only if both ends are RGB colors; an indexed or default color switches to the
 *       target at the end, and so do the text attributes (bold, dim and the others);</li>
 *   <li>a transition requested while the spinner does not animate, and one with a zero duration, is
 *       applied at once, and {@link #stop()} and {@link #suspend()} finish a running transition at
 *       once, so a spinner that does not animate never sits half way.</li>
 * </ul>
 *
 * <h2>Timing</h2>
 * <p>Every accepted tick advances exactly one frame. The ticks come from {@code Cmd.every}, which
 * fires on multiples of the interval on one time line: the animation does not drift, a restart keeps
 * the phase, and spinners with the same interval turn in step. A tick that is late because the event
 * loop was busy fires once and is not caught up, so under load a spinner slows down rather than
 * skipping frames. Transition progress is measured with the instants the ticks carry, which come from
 * the event loop's clock: if that clock steps back, the tick counts as no progress - the blend holds
 * where it stood and continues from there with the following ticks; if it jumps forward, the
 * transition finishes.</p>
 *
 * <h2>Performance Notes</h2>
 * <p>{@link #handle(Msg)} does constant work and allocates a few small objects per accepted tick - the
 * tick message, its timer command and the dispatch result. {@link #render(ScreenBuffer, Region, Theme)}
 * is linear in the length of the current frame and the area of the region. The frame set is indexed
 * once, at construction.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. A spinner is confined to the thread that runs its view - in an application the
 * event loop thread. No thread check is made. The mapping function of the timer commands reads no
 * mutable state, so it may be applied on any thread and at any later time.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * Spinner spinner = new Spinner(Spinner.Frames.LINE);
 * Cmd first = spinner.start();                          // return it from onEnter
 *
 * // later, when the tick message arrives in the view's handle:
 * DispatchResult result = spinner.handle(tickMessage);  // frame "\" and the next tick
 *
 * Theme theme = Theme.dark();
 * spinner.transitionTo(theme.baseStyle().withForeground(theme.success()), Duration.ofMillis(600));
 *
 * ScreenBuffer screen = new ScreenBuffer(20, 1);
 * spinner.render(screen, new Region(0, 0, spinner.frames().width(), 1), theme);
 *
 * spinner.stop();                                       // the pending tick is swallowed
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Frames
 * @see Cmd#every(Duration, java.util.function.Function)
 * @see Color#lerp(Color, Color, double)
 * @since 0.1.0
 */
public final class Spinner {

    /**
     * The longest transition duration accepted by {@link #transitionTo(Style, Duration)}.
     *
     * <p>{@code Long.MAX_VALUE} nanoseconds, about 292 years: progress is computed from
     * {@link Duration#toNanos()}, which overflows for anything longer.</p>
     */
    @NotNull
    private static final Duration MAX_TRANSITION = Duration.ofNanos(Long.MAX_VALUE);

    /**
     * The frame set given at construction.
     */
    @NotNull
    private final Frames frames;

    /**
     * The frames of {@link #frames}, indexed by grapheme cluster, in the same order.
     *
     * <p>Built once so that rendering can clip a frame at the region edge by cluster without indexing
     * it again every frame.</p>
     */
    @NotNull
    @Unmodifiable
    private final List<GraphemeLine> lines;

    /**
     * The index of the frame shown, in {@code [0, frames.frames().size())}.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    private int frameIndex;

    /**
     * Whether the owner wants the spinner to animate: set by {@link #start()}, cleared by
     * {@link #stop()}.
     *
     * <p>Confined to the event loop thread.</p>
     */
    private boolean running;

    /**
     * Whether the owner's view is covered: set by {@link #suspend()}, cleared only by
     * {@link #resume()}.
     *
     * <p>Confined to the event loop thread.</p>
     */
    private boolean suspended;

    /**
     * The identity of the one live tick chain.
     *
     * <p>Incremented by every lifecycle method and every accepted tick, so a tick carrying any other
     * value is stale. Confined to the event loop thread.</p>
     */
    private long tag;

    /**
     * The explicit style, or the target of the running transition; {@code null} while the theme
     * default is used.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @Nullable
    private Style style;

    /**
     * The running blend towards {@link #style}; {@code null} while no transition runs.
     *
     * <p>Only ever non-null while the spinner animates and {@link #style} is set. Confined to the event
     * loop thread.</p>
     */
    @Nullable
    private Transition transition;

    /**
     * Creates a stopped spinner with the {@link Frames#DOTS} frame set.
     *
     * <p>Equivalent to {@code new Spinner(Spinner.Frames.DOTS)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Spinner spinner = new Spinner();
     * spinner.frame();   // "⠋"
     * }</pre>
     */
    public Spinner() {
        this(Frames.DOTS);
    }

    /**
     * Creates a stopped spinner with a frame set.
     *
     * <p>The spinner shows frame {@code 0}, is neither running nor suspended, has no explicit style and
     * no transition.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Spinner arrows = new Spinner(new Spinner.Frames(List.of("←", "↑", "→", "↓"), Duration.ofMillis(120)));
     * }</pre>
     *
     * @param frames the frame set to animate; must not be {@code null}
     * @throws NullPointerException if {@code frames} is {@code null}; the message is {@code "frames"}
     */
    public Spinner(@NotNull final Frames frames) {
        this.frames = Objects.requireNonNull(frames, "frames");
        final List<GraphemeLine> indexed = new ArrayList<>(frames.frames().size());
        for (final String frame : frames.frames()) {
            indexed.add(GraphemeLine.of(frame));
        }
        this.lines = List.copyOf(indexed);
    }

    /**
     * Returns the frame set given at construction.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Region region = new Region(2, 0, spinner.frames().width(), 1);
     * }</pre>
     *
     * @return the frame set; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Frames frames() {
        return this.frames;
    }

    /**
     * Returns the index of the frame shown.
     *
     * <p>Starts at {@code 0}, advances by one for every accepted tick and wraps around after the last
     * frame. Starting, stopping, suspending and resuming do not change it.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new Spinner().frameIndex();   // 0
     * }</pre>
     *
     * @return the index, in {@code [0, frames().frames().size())}
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int frameIndex() {
        return this.frameIndex;
    }

    /**
     * Returns the frame shown.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new Spinner(Spinner.Frames.LINE).frame();   // "-"
     * }</pre>
     *
     * @return {@code frames().frames().get(frameIndex())}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public String frame() {
        return this.frames.frames().get(this.frameIndex);
    }

    /**
     * Returns whether the owner has started the spinner.
     *
     * <p>Independent of suspension: a started spinner whose view is covered is running but does not
     * animate. It also stays {@code true} when the owner dropped a returned command and the chain was
     * lost.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd first = spinner.start();
     * spinner.isRunning();   // true
     * }</pre>
     *
     * @return {@code true} between {@link #start()} and the next {@link #stop()}
     */
    @Contract(pure = true)
    public boolean isRunning() {
        return this.running;
    }

    /**
     * Returns whether the spinner is suspended.
     *
     * <p>Independent of running: a spinner may be suspended before it is started, and {@link #stop()}
     * and {@link #start()} leave the suspension as it is, so a suspended spinner never animates. Only
     * {@link #resume()} ends it - from {@code onResume}, or from {@code onExit} after {@code stop()} for a
     * view exited while covered.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * spinner.suspend();
     * spinner.isSuspended();   // true
     * }</pre>
     *
     * @return {@code true} between {@link #suspend()} and the next {@link #resume()}
     */
    @Contract(pure = true)
    public boolean isSuspended() {
        return this.suspended;
    }

    /**
     * Returns whether the spinner animates: it is running and not suspended.
     *
     * <p>Only an animating spinner accepts ticks and runs transitions.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd first = spinner.start();
     * spinner.suspend();
     * spinner.isAnimating();   // false
     * }</pre>
     *
     * @return {@code isRunning() && !isSuspended()}
     */
    @Contract(pure = true)
    public boolean isAnimating() {
        return this.running && !this.suspended;
    }

    /**
     * Returns whether a style transition is running.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd first = spinner.start();
     * spinner.transitionTo(Style.DEFAULT.withForeground(Color.rgb(152, 195, 121)), Duration.ofMillis(400));
     * spinner.isTransitioning();   // true until the transition has finished
     * }</pre>
     *
     * @return {@code true} while {@link #currentStyle(Theme)} is a blend rather than {@link #style()}
     */
    @Contract(pure = true)
    public boolean isTransitioning() {
        return this.transition != null;
    }

    /**
     * Starts the animation and returns the command for its first tick.
     *
     * <p>Marks the spinner running. If it is suspended, nothing is scheduled: the chain begins with
     * {@link #resume()}. Otherwise the returned command is a {@code Cmd.every} timer with the frame
     * set's interval whose message this spinner's {@link #handle(Msg)} accepts.</p>
     *
     * <p>The method is safe to call at any time. Called while the spinner already animates, it
     * replaces the live chain - the tick issued before becomes stale - so the speed never doubles; and
     * a chain that was lost, because a command was dropped or the owner's view left the stack, is
     * recovered. The frame, the style and a running transition are not changed. Because the timer is
     * aligned, a restart keeps the phase.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onEnter(ViewContext context) {
     *     return spinner.start();
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Sets {@link #isRunning()}; every tick issued before becomes stale.</p>
     *
     * @return the first tick, a {@link Cmd.Tick}; {@link Cmd#none()} while suspended; never
     *         {@code null}; must be returned to the view stack
     */
    @CheckReturnValue
    @NonBlocking
    @NotNull
    public Cmd start() {
        this.running = true;
        this.tag++;
        return this.suspended ? Cmd.none() : schedule();
    }

    /**
     * Stops the animation.
     *
     * <p>Marks the spinner stopped. A tick still pending is swallowed by {@link #handle(Msg)} when it
     * arrives, and nothing is scheduled after it. A running transition finishes at once:
     * {@link #currentStyle(Theme)} shows its target. The frame, the style and the suspension are kept,
     * so a {@link #start()} that follows while the owner's view is still covered schedules nothing.
     * Calling it again changes nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onExit() {
     *     spinner.stop();
     *     return spinner.resume();   // ends a suspension left by an exit while covered; Cmd.none()
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Clears {@link #isRunning()} and {@link #isTransitioning()}; every tick issued before becomes
     * stale.</p>
     */
    @NonBlocking
    public void stop() {
        this.running = false;
        this.transition = null;
        this.tag++;
    }

    /**
     * Pauses the animation, typically because the owner's view is covered.
     *
     * <p>A tick still pending is swallowed when it arrives. A running transition finishes at once. The
     * running state is kept, so {@link #resume()} continues the animation of a running spinner. Calling
     * it again changes nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onSuspend() {
     *     spinner.suspend();
     *     return Cmd.none();
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Sets {@link #isSuspended()}, clears {@link #isTransitioning()}; every tick issued before becomes
     * stale.</p>
     */
    @NonBlocking
    public void suspend() {
        this.suspended = true;
        this.transition = null;
        this.tag++;
    }

    /**
     * Ends a pause and returns the command that continues the animation.
     *
     * <p>If the spinner is running, the returned command is its next tick and the frame continues where
     * it stood. If it is stopped - also when it was stopped while suspended - nothing is scheduled, so
     * a {@code resume()} in {@code onResume} never restarts a spinner the owner stopped, and a
     * {@code resume()} after {@link #stop()} in {@code onExit} only ends the suspension of a view exited
     * while covered. Calling it without a preceding {@link #suspend()} is allowed; for a running spinner
     * it has the effect of {@link #start()}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onResume() {
     *     return spinner.resume();
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Clears {@link #isSuspended()}; every tick issued before becomes stale.</p>
     *
     * @return the next tick, a {@link Cmd.Tick}, if running; otherwise {@link Cmd#none()}; never
     *         {@code null}; must be returned to the view stack
     */
    @CheckReturnValue
    @NonBlocking
    @NotNull
    public Cmd resume() {
        this.suspended = false;
        this.tag++;
        return this.running ? schedule() : Cmd.none();
    }

    /**
     * Handles a message: advances the animation for this spinner's current tick.
     *
     * <ol>
     *   <li>A message that is not a tick of this spinner - input, application messages, the tick of
     *       another spinner - is {@link DispatchResult#ignored() ignored}.</li>
     *   <li>A stale tick of this spinner - issued before the last {@link #start()}, {@link #stop()},
     *       {@link #suspend()} or {@link #resume()}, or delivered a second time - is
     *       {@link DispatchResult#consumed() consumed} without changing anything or scheduling
     *       anything.</li>
     *   <li>The current tick advances the frame by one, wrapping around, advances a running transition
     *       to the tick's instant, and is consumed with the command for the next tick.</li>
     * </ol>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public DispatchResult handle(Msg msg) {
     *     DispatchResult spun = spinner.handle(msg);
     *     if (spun.isConsumed()) {
     *         return spun;
     *     }
     *     return msg instanceof Msg.Input(KeyEvent key) ? Keymap.dispatch(keymap, key) : DispatchResult.ignored();
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Only the current tick changes state: {@link #frameIndex()} and the transition progress; the tick
     * itself becomes stale.</p>
     *
     * @param msg the message; must not be {@code null}
     * @return {@link DispatchResult#ignored()} for a message that is not this spinner's tick,
     *         {@link DispatchResult#consumed()} for a stale tick, or a {@link DispatchResult.Consumed}
     *         carrying the next {@link Cmd.Tick} for the current tick; never {@code null}; its command
     *         must be returned to the view stack
     * @throws NullPointerException if {@code msg} is {@code null}; the message is {@code "msg"}
     */
    @CheckReturnValue
    @NonBlocking
    @NotNull
    public DispatchResult handle(@NotNull final Msg msg) {
        Objects.requireNonNull(msg, "msg");
        if (!(msg instanceof SpinTick(Spinner owner, long issued, Instant at)) || owner != this) {
            return DispatchResult.ignored();
        }
        if (issued != this.tag) {
            return DispatchResult.consumed();
        }
        this.tag++;
        this.frameIndex = (this.frameIndex + 1) % this.frames.frames().size();
        advanceTransition(at);
        return DispatchResult.consumed(schedule());
    }

    /**
     * Returns the explicit style.
     *
     * <p>While a transition runs, this is its target. Empty while the spinner uses the theme default,
     * the theme's accent color on the theme's background.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new Spinner().style();   // Optional.empty()
     * }</pre>
     *
     * @return the style set with {@link #setStyle(Style)} or {@link #transitionTo(Style, Duration)};
     *         empty for the theme default; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<Style> style() {
        return Optional.ofNullable(this.style);
    }

    /**
     * Sets the style at once.
     *
     * <p>A running transition is abandoned; the new style is shown from the next render on.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Theme theme = Theme.dark();
     * spinner.setStyle(theme.baseStyle().withForeground(theme.error()).withBold(true));
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Sets {@link #style()}, clears {@link #isTransitioning()}.</p>
     *
     * @param style the style to draw the frames with; must not be {@code null}
     * @throws NullPointerException if {@code style} is {@code null}; the message is {@code "style"}
     */
    @NonBlocking
    public void setStyle(@NotNull final Style style) {
        this.style = Objects.requireNonNull(style, "style");
        this.transition = null;
    }

    /**
     * Blends from the style currently shown to a target style over a duration.
     *
     * <p>If the spinner does not {@linkplain #isAnimating() animate}, or the duration is zero, the
     * target is applied at once, exactly like {@link #setStyle(Style)}. Otherwise the transition starts
     * from the style shown now:</p>
     * <ul>
     *   <li>without a running transition, the explicit style, or the theme default if none is set;</li>
     *   <li>during a transition from an explicit style, the blend shown at its current progress;</li>
     *   <li>during a transition from the theme default, the theme default if less than half of it has
     *       passed, else its target.</li>
     * </ul>
     * <p>The progress is advanced only by accepted ticks, at the spinner's interval, and anchored on
     * the first of them, which counts as one interval. Foreground and background of RGB colors blend
     * linearly; any other color and all text attributes switch to the target at the end.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * case JobDone done -> {
     *     Theme theme = AetherContext.current().theme();
     *     spinner.transitionTo(theme.baseStyle().withForeground(theme.success()), Duration.ofMillis(400));
     *     yield DispatchResult.consumed();
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Sets {@link #style()} to {@code target} in every case; {@link #isTransitioning()} becomes
     * {@code true} only if the spinner animates and the duration is positive.</p>
     *
     * @param target   the style at the end of the transition; must not be {@code null}
     * @param duration how long the transition lasts; must not be {@code null}, negative, or longer than
     *                 {@code Long.MAX_VALUE} nanoseconds; zero for an immediate change
     * @throws NullPointerException     if {@code target} or {@code duration} is {@code null}, checked in
     *                                  that order; the message names the parameter
     * @throws IllegalArgumentException if {@code duration} is negative (message
     *                                  {@code "duration must not be negative: <duration>"}) or longer
     *                                  than {@code Long.MAX_VALUE} nanoseconds (message
     *                                  {@code "duration must be at most PT2562047H47M16.854775807S: "}
     *                                  followed by the duration)
     */
    @NonBlocking
    public void transitionTo(@NotNull final Style target, @NotNull final Duration duration) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(duration, "duration");
        if (duration.isNegative()) {
            throw new IllegalArgumentException("duration must not be negative: " + duration);
        }
        if (duration.compareTo(MAX_TRANSITION) > 0) {
            throw new IllegalArgumentException("duration must be at most " + MAX_TRANSITION + ": " + duration);
        }
        if (duration.isZero() || !isAnimating()) {
            setStyle(target);
            return;
        }
        final Transition old = this.transition;
        final Style from;
        if (old == null) {
            from = this.style;
        } else {
            // A running transition implies an explicit target in this.style.
            final Style oldTarget = Objects.requireNonNull(this.style, "style");
            final Style oldFrom = old.from();
            if (oldFrom != null) {
                from = blend(oldFrom, oldTarget, old.progress());
            } else {
                from = old.progress() >= 0.5 ? oldTarget : null;
            }
        }
        this.style = target;
        this.transition = new Transition(from, duration, null, 0.0);
    }

    /**
     * Returns the style the frame is drawn with now.
     *
     * <p>Without a transition, the explicit style, or the theme default
     * {@code theme.baseStyle().withForeground(theme.accent())}. During a transition, the blend of its
     * start style - the theme default if it started there - and its target at the current progress.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Theme theme = Theme.dark();
     * new Spinner().currentStyle(theme).equals(theme.baseStyle().withForeground(theme.accent()));   // true
     * }</pre>
     *
     * @param theme the theme that supplies the default style; must not be {@code null}
     * @return the style shown; never {@code null}
     * @throws NullPointerException if {@code theme} is {@code null}; the message is {@code "theme"}
     */
    @Contract(pure = true)
    @NotNull
    public Style currentStyle(@NotNull final Theme theme) {
        Objects.requireNonNull(theme, "theme");
        final Style fallback = theme.baseStyle().withForeground(theme.accent());
        final Style target = this.style;
        if (target == null) {
            return fallback;
        }
        final Transition running = this.transition;
        if (running == null) {
            return target;
        }
        final Style from = running.from();
        return blend(from != null ? from : fallback, target, running.progress());
    }

    /**
     * Draws the current frame into a region of a screen buffer.
     *
     * <ol>
     *   <li>An empty region draws nothing.</li>
     *   <li>Every cell of the region is filled with a space in {@code theme.baseStyle()}.</li>
     *   <li>The first row of the region shows the current frame in {@link #currentStyle(Theme)}, from the
     *       left edge of the region. Nothing is drawn outside the region; a wide character that does not
     *       fit completely is left out and its cells keep the fill.</li>
     * </ol>
     * <p>The frame is drawn in every state: a stopped spinner shows the frame it stopped at, and a view
     * that wants it gone simply does not render it. The region may extend beyond the buffer; the part
     * outside is clipped. The buffer's cursor is never set or hidden, and no state of the spinner
     * changes, so rendering twice gives the same cells.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public void render(ScreenBuffer screen) {
     *     Theme theme = AetherContext.current().theme();
     *     if (screen.height() > 2) {
     *         spinner.render(screen, new Region(2, 2, spinner.frames().width(), 1), theme);
     *     }
     * }
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Linear in the area of the region and the length of the frame; allocates one string per drawn
     * character.</p>
     *
     * @param screen the buffer to draw into; must not be {@code null}
     * @param region the cells the spinner occupies; the frame uses its first row; must not be
     *               {@code null}
     * @param theme  the theme that supplies the fill and the default style; must not be {@code null}
     * @throws NullPointerException if {@code screen}, {@code region} or {@code theme} is {@code null},
     *                              checked in that order; the message names the parameter
     */
    @NonBlocking
    public void render(@NotNull final ScreenBuffer screen, @NotNull final Region region,
                       @NotNull final Theme theme) {
        Objects.requireNonNull(screen, "screen");
        Objects.requireNonNull(region, "region");
        Objects.requireNonNull(theme, "theme");
        if (region.isEmpty()) {
            return;
        }
        screen.fill(region.x(), region.y(), region.width(), region.height(), new Cell(" ", theme.baseStyle()));
        final Style shown = currentStyle(theme);
        final GraphemeLine line = this.lines.get(this.frameIndex);
        final int width = region.width();
        for (int cluster = 0; cluster < line.clusterCount(); cluster++) {
            final int relative = line.column(cluster);
            if (relative >= width) {
                return;
            }
            final int clusterWidth = line.width(cluster);
            if (clusterWidth == 0) {
                continue;
            }
            if (relative + clusterWidth > width) {
                return;
            }
            screen.putString(region.x() + relative, region.y(), line.cluster(cluster), shown);
        }
    }

    /**
     * Creates the timer command for the next tick of the current chain.
     *
     * <p>The chain's identity is copied into a local before the mapping function is created: the
     * function runs later, and reading {@link #tag} at that time would make every stale tick look
     * current.</p>
     *
     * @return a new aligned {@link Cmd.Tick} at the frame set's interval; never {@code null}
     */
    @Contract("-> new")
    @NotNull
    private Cmd schedule() {
        final long issued = this.tag;
        return Cmd.every(this.frames.interval(), at -> new SpinTick(this, issued, at));
    }

    /**
     * Advances the running transition, if any, to the instant of an accepted tick.
     *
     * <p>A transition without an anchor is anchored one interval before the tick, because the request
     * happened some time during the interval that ends with this tick. Progress is the elapsed share of
     * the duration, and the transition is cleared once the whole duration has passed, so a stored
     * progress is always below {@code 1}.</p>
     *
     * <p>If the clock stepped back behind the anchor, the progress is kept and the anchor is moved to
     * the instant at which the kept progress would have been reached on the new time line. The tick
     * thus counts as no progress, and the following ticks continue the blend from where it stood
     * instead of showing the start style until the clock has caught up with the old anchor.</p>
     *
     * @param at the instant the tick fired; must not be {@code null}
     */
    private void advanceTransition(@NotNull final Instant at) {
        final Transition running = this.transition;
        if (running == null) {
            return;
        }
        final Instant anchor = running.startedAt();
        final Instant start = anchor != null ? anchor : at.minus(this.frames.interval());
        final Duration elapsed = Duration.between(start, at);
        if (elapsed.isNegative()) {
            // Only a stored anchor can lie after the tick; the stored progress is in [0.0, 1.0) and the
            // duration at most MAX_TRANSITION, so the product fits in a long.
            final long held = Math.round(running.progress() * running.duration().toNanos());
            this.transition = new Transition(running.from(), running.duration(), at.minusNanos(held),
                running.progress());
            return;
        }
        final double progress;
        if (elapsed.compareTo(running.duration()) >= 0) {
            progress = 1.0;
        } else {
            // elapsed is below the duration, which is at most MAX_TRANSITION, so toNanos cannot overflow.
            progress = elapsed.toNanos() / (double) running.duration().toNanos();
        }
        this.transition = progress >= 1.0 ? null : new Transition(running.from(), running.duration(), start, progress);
    }

    /**
     * Blends two styles at a progress.
     *
     * <p>Only the colors are interpolated, with {@link Color#lerp(Color, Color, double)}; the text
     * attributes are those of {@code from} until the end, because an attribute has no intermediate
     * value. At {@code t >= 1.0} the result is {@code to} itself.</p>
     *
     * @param from the style at progress {@code 0}; must not be {@code null}
     * @param to   the style at progress {@code 1}; must not be {@code null}
     * @param t    the progress, in {@code [0.0, 1.0]}
     * @return the blended style; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static Style blend(@NotNull final Style from, @NotNull final Style to, final double t) {
        if (t >= 1.0) {
            return to;
        }
        return new Style(Color.lerp(from.foreground(), to.foreground(), t),
                Color.lerp(from.background(), to.background(), t),
                from.bold(), from.dim(), from.italic(), from.underline(), from.reverse(), from.strikethrough());
    }

    /**
     * A frame set: the frames a spinner shows in turn and the interval between two frames.
     *
     * <p>A frame is any single line of text. For a steady look all frames should have the same display
     * width, as in the built-in sets; {@link #width()} is the widest, the number of columns a region
     * needs so that no frame is clipped. The empty string is a valid frame that shows nothing.</p>
     *
     * <h2>Built-in Sets</h2>
     * <ul>
     *   <li>{@link #DOTS} - braille dots, 80 ms, width 1;</li>
     *   <li>{@link #LINE} - {@code - \ | /}, 130 ms, width 1;</li>
     *   <li>{@link #ELLIPSIS} - growing dots, 400 ms, width 3.</li>
     * </ul>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * Spinner.Frames moon = new Spinner.Frames(
     *         List.of("🌑", "🌒", "🌓", "🌔"), Duration.ofMillis(150));
     * moon.width();   // 2
     * Spinner spinner = new Spinner(moon);
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable; an instance may be shared between threads and spinners.</p>
     *
     * @param frames   the frames in display order; copied; never empty, no element {@code null}, and no
     *                 frame contains a control character, U+2028, U+2029 or an unpaired surrogate
     * @param interval the time between two frames; positive
     * @see Spinner#Spinner(Frames)
     */
    public record Frames(@NotNull List<String> frames, @NotNull Duration interval) {

        /**
         * Ten braille patterns tracing a dot around a square, one every 80 ms.
         *
         * <p>The frames are U+280B, U+2819, U+2839, U+2838, U+283C, U+2834, U+2826, U+2827, U+2807 and
         * U+280F (BRAILLE PATTERN DOTS-124, -145, -1245, -456, -3456, -356, -236, -1236, -123 and -1234);
         * each is one column wide.</p>
         */
        @NotNull
        public static final Frames DOTS = new Frames(List.of("\u280B", "\u2819", "\u2839", "\u2838", "\u283C",
                "\u2834", "\u2826", "\u2827", "\u2807", "\u280F"), Duration.ofMillis(80));

        /**
         * A rotating line drawn with {@code - \ | /}, one frame every 130 ms.
         *
         * <p>Plain ASCII, so it works with any font; one column wide.</p>
         */
        @NotNull
        public static final Frames LINE = new Frames(List.of("-", "\\", "|", "/"), Duration.ofMillis(130));

        /**
         * Growing dots {@code ".  "}, {@code ".. "}, {@code "..."} and a blank {@code "   "}, one frame
         * every 400 ms.
         *
         * <p>Three columns wide; suited to follow a label such as {@code "Loading"}.</p>
         */
        @NotNull
        public static final Frames ELLIPSIS = new Frames(List.of(".  ", ".. ", "...", "   "), Duration.ofMillis(400));

        /**
         * U+2028 LINE SEPARATOR, refused in a frame like a line break.
         */
        private static final char LINE_SEPARATOR = '\u2028';

        /**
         * U+2029 PARAGRAPH SEPARATOR, refused in a frame like a line break.
         */
        private static final char PARAGRAPH_SEPARATOR = '\u2029';

        /**
         * Validates the components and copies the frames.
         *
         * <p>The checks run in this order: {@code frames} not {@code null}, {@code interval} not
         * {@code null}, no {@code null} element, at least one frame, a positive interval, and every frame
         * accepted as a single line. A frame with a control character, U+2028 LINE SEPARATOR, U+2029
         * PARAGRAPH SEPARATOR or an unpaired surrogate is rejected because the buffer would draw it
         * with a width different from the measured one.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * Spinner.Frames blink = new Spinner.Frames(List.of("*", " "), Duration.ofMillis(500));
         * }</pre>
         *
         * @param frames   the frames in display order; must not be {@code null}, empty or contain
         *                 {@code null}; copied, so later changes to the list have no effect
         * @param interval the time between two frames; must not be {@code null}, zero or negative
         * @throws NullPointerException     if {@code frames} or {@code interval} is {@code null} (the message
         *                                  names it), or an element of {@code frames} is {@code null}
         * @throws IllegalArgumentException if {@code frames} is empty (message
         *                                  {@code "frames must not be empty"}), {@code interval} is not
         *                                  positive (message {@code "interval must be positive: <interval>"}),
         *                                  or a frame contains a control character, U+2028, U+2029 or an
         *                                  unpaired surrogate
         *                                  (message {@code "frame <index> "} followed by the reason)
         */
        public Frames {
            Objects.requireNonNull(frames, "frames");
            Objects.requireNonNull(interval, "interval");
            frames = List.copyOf(frames);
            if (frames.isEmpty()) {
                throw new IllegalArgumentException("frames must not be empty");
            }
            if (interval.isNegative() || interval.isZero()) {
                throw new IllegalArgumentException("interval must be positive: " + interval);
            }
            for (int index = 0; index < frames.size(); index++) {
                final String frame = frames.get(index);
                try {
                    GraphemeLine.of(frame);
                } catch (final IllegalArgumentException rejected) {
                    throw new IllegalArgumentException("frame " + index + " " + rejected.getMessage(), rejected);
                }
                // A frame is one line: the separators are refused like the control characters, which
                // GraphemeLine already refuses.
                for (int at = 0; at < frame.length(); at++) {
                    if (frame.charAt(at) == LINE_SEPARATOR || frame.charAt(at) == PARAGRAPH_SEPARATOR) {
                        throw new IllegalArgumentException(
                                "frame " + index + " text contains a line or paragraph separator at index " + at);
                    }
                }
            }
        }

        /**
         * Returns the frames.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * Spinner.Frames.LINE.frames();   // ["-", "\", "|", "/"]
         * }</pre>
         *
         * @return the validated frames in display order; unmodifiable; never empty; never {@code null}
         */
        @Override
        @Contract(pure = true)
        @NotNull
        @Unmodifiable
        public List<String> frames() {
            return this.frames;
        }

        /**
         * Returns the display width of the widest frame.
         *
         * <p>Measured with {@link TextWidth}, the rules the screen buffer draws with. A region this wide
         * shows every frame completely.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * Spinner.Frames.ELLIPSIS.width();   // 3
         * }</pre>
         *
         * <h4>Performance Notes</h4>
         * <p>Computed on every call; linear in the total length of the frames.</p>
         *
         * @return the largest display width of a frame; {@code 0} if every frame is empty
         */
        @Contract(pure = true)
        @Range(from = 0, to = Integer.MAX_VALUE)
        public int width() {
            int widest = 0;
            for (final String frame : this.frames) {
                widest = Math.max(widest, TextWidth.of(frame));
            }
            return widest;
        }
    }

    /**
     * The tick message a spinner schedules for itself.
     *
     * <p>Private so that no one else can create or match it; views only forward messages to
     * {@link Spinner#handle(Msg)}. The owner is compared by identity.</p>
     *
     * @param owner the spinner that issued the tick; never {@code null}
     * @param tag   the identity of the chain the tick belongs to
     * @param at    the instant the tick fired; never {@code null}
     */
    private record SpinTick(@NotNull Spinner owner, long tag, @NotNull Instant at) implements Msg {

        /**
         * Validates the components.
         *
         * @param owner the spinner that issued the tick; must not be {@code null}
         * @param tag   the identity of the chain the tick belongs to
         * @param at    the instant the tick fired; must not be {@code null}
         * @throws NullPointerException if {@code owner} or {@code at} is {@code null}; the message names it
         */
        private SpinTick {
            Objects.requireNonNull(owner, "owner");
            Objects.requireNonNull(at, "at");
        }
    }

    /**
     * A running style transition.
     *
     * <p>Groups the values that exist only while a blend runs, so that "no transition" is a single
     * {@code null} field. The target is not part of it: it is the spinner's explicit style.</p>
     *
     * @param from      the start style; {@code null} for the theme default
     * @param duration  the length of the transition; positive
     * @param startedAt the anchor the progress is measured from; {@code null} until the first tick after
     *                  the request
     * @param progress  the share of the duration that has passed, in {@code [0.0, 1.0)}
     */
    private record Transition(@Nullable Style from, @NotNull Duration duration, @Nullable Instant startedAt,
                              double progress) {

        /**
         * Validates the components.
         *
         * @param from      the start style; {@code null} for the theme default
         * @param duration  the length of the transition; must not be {@code null}, zero or negative
         * @param startedAt the anchor of the progress; {@code null} if not yet anchored
         * @param progress  the passed share of the duration; must be in {@code [0.0, 1.0)}, not NaN
         * @throws NullPointerException     if {@code duration} is {@code null}; the message is
         *                                  {@code "duration"}
         * @throws IllegalArgumentException if {@code duration} is not positive or {@code progress} is out of
         *                                  range
         */
        private Transition {
            Objects.requireNonNull(duration, "duration");
            if (duration.isNegative() || duration.isZero()) {
                throw new IllegalArgumentException("duration must be positive: " + duration);
            }
            if (!(progress >= 0.0 && progress < 1.0)) {
                throw new IllegalArgumentException("progress must be in [0.0, 1.0): " + progress);
            }
        }
    }
}
