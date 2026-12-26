package de.splatgames.aether.tui.widgets;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Color;
import de.splatgames.aether.tui.render.Frame;
import de.splatgames.aether.tui.render.Position;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.TeaView;
import de.splatgames.aether.tui.view.TeaViewHost;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.view.ViewStack;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers frame sets, the tick chain and its stale-tick rejection, style transitions and rendering of
 * {@link Spinner}, alone and wired into a {@link ViewStack} and a {@link TeaViewHost}. Instants are
 * constructed, never read from a clock.
 */
class SpinnerTest {

    @NotNull
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    @NotNull
    private static final Theme THEME = Theme.dark();
    @NotNull
    private static final Style BASE = THEME.baseStyle();
    @NotNull
    private static final Style ACCENT = BASE.withForeground(Color.hex(0x61AFEF));
    @NotNull
    private static final Color BACKGROUND = Color.rgb(10, 10, 10);
    @NotNull
    private static final String GLOBE = Character.toString(0x1F30D);

    @NotNull
    private static Cmd.Tick tickOf(@NotNull final Cmd cmd) {
        return assertInstanceOf(Cmd.Tick.class, cmd);
    }

    @NotNull
    private static Msg fire(@NotNull final Cmd cmd, @NotNull final Instant at) {
        final Msg msg = tickOf(cmd).message().apply(at);
        assertNotNull(msg);
        return msg;
    }

    @NotNull
    private static Msg fire(@NotNull final Cmd cmd) {
        return fire(cmd, T0);
    }

    // The view stack wraps the commands of its views in batches, so they are flattened before the
    // ticks among them are counted.
    @NotNull
    private static List<Cmd.Tick> ticks(@NotNull final Cmd cmd) {
        return switch (cmd) {
            case Cmd.None none -> List.of();
            case Cmd.Batch batch -> batch.commands().stream().flatMap(element -> ticks(element).stream()).toList();
            case Cmd.Run<?> run -> List.of();
            case Cmd.Tick tick -> List.of(tick);
            case Cmd.Quit quit -> List.of();
            case Cmd.SetMouseMode mode -> List.of();
        };
    }

    @NotNull
    private static Cmd commandOf(@NotNull final DispatchResult result) {
        return assertInstanceOf(DispatchResult.Consumed.class, result).command();
    }

    @NotNull
    private static Spinner spinner(@NotNull final Duration interval, @NotNull final String... frames) {
        return new Spinner(new Spinner.Frames(List.of(frames), interval));
    }

    @NotNull
    private static Style fg(final int red, final int green, final int blue) {
        return Style.of(Color.rgb(red, green, blue), BACKGROUND);
    }

    // Delivers the current tick at an instant and returns the command for the next one.
    @NotNull
    private static Cmd advance(@NotNull final Spinner spinner, @NotNull final Cmd current, @NotNull final Instant at) {
        final Cmd next = commandOf(spinner.handle(fire(current, at)));
        assertEquals(1, ticks(next).size());
        return next;
    }

    @NotNull
    private static ScreenBuffer filled(final int width, final int height) {
        final ScreenBuffer screen = new ScreenBuffer(width, height);
        screen.fill(0, 0, width, height, new Cell("x", Style.DEFAULT));
        return screen;
    }

    private record Ping() implements Msg {
    }

    @Nested
    class FramesTests {

        @Test
        void builtInSetsHaveExpectedIntervalsAndWidths() {
            assertEquals(List.of("⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧",
                    "⠇", "⠏"), Spinner.Frames.DOTS.frames());
            assertEquals(Duration.ofMillis(80), Spinner.Frames.DOTS.interval());
            assertEquals(1, Spinner.Frames.DOTS.width());
            assertEquals(List.of("-", "\\", "|", "/"), Spinner.Frames.LINE.frames());
            assertEquals(Duration.ofMillis(130), Spinner.Frames.LINE.interval());
            assertEquals(1, Spinner.Frames.LINE.width());
            assertEquals(List.of(".  ", ".. ", "...", "   "), Spinner.Frames.ELLIPSIS.frames());
            assertEquals(Duration.ofMillis(400), Spinner.Frames.ELLIPSIS.interval());
            assertEquals(3, Spinner.Frames.ELLIPSIS.width());
        }

        @Test
        void rejectsNullFrames() {
            final NullPointerException thrown = assertThrows(NullPointerException.class,
                    () -> new Spinner.Frames(null, Duration.ofMillis(1)));
            assertEquals("frames", thrown.getMessage());
        }

        @Test
        void rejectsNullElement() {
            assertThrows(NullPointerException.class,
                    () -> new Spinner.Frames(Arrays.asList("a", null), Duration.ofMillis(1)));
        }

        @Test
        void rejectsNullInterval() {
            final NullPointerException thrown = assertThrows(NullPointerException.class,
                    () -> new Spinner.Frames(List.of("a"), null));
            assertEquals("interval", thrown.getMessage());
        }

        @Test
        void rejectsEmptyFrames() {
            final IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new Spinner.Frames(List.of(), Duration.ofMillis(1)));
            assertEquals("frames must not be empty", thrown.getMessage());
        }

        @Test
        void rejectsZeroInterval() {
            final IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new Spinner.Frames(List.of("a"), Duration.ZERO));
            assertEquals("interval must be positive: PT0S", thrown.getMessage());
        }

        @Test
        void rejectsNegativeInterval() {
            final IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new Spinner.Frames(List.of("a"), Duration.ofMillis(-1)));
            assertEquals("interval must be positive: PT-0.001S", thrown.getMessage());
        }

        @Test
        void rejectsControlCharacterWithFrameIndex() {
            final IllegalArgumentException first = assertThrows(IllegalArgumentException.class,
                    () -> new Spinner.Frames(List.of("a\tb"), Duration.ofMillis(1)));
            assertEquals("frame 0 text contains a control character or unpaired surrogate at index 1",
                    first.getMessage());
            assertInstanceOf(IllegalArgumentException.class, first.getCause());
            final IllegalArgumentException second = assertThrows(IllegalArgumentException.class,
                    () -> new Spinner.Frames(List.of("ok", "\u001B[31m"), Duration.ofMillis(1)));
            assertTrue(second.getMessage().startsWith("frame 1 "), second.getMessage());
        }

        @Test
        void rejectsUnpairedSurrogate() {
            final IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new Spinner.Frames(List.of("\uD800"), Duration.ofMillis(1)));
            assertTrue(thrown.getMessage().startsWith("frame 0 "), thrown.getMessage());
        }

        @Test
        void rejectsLineAndParagraphSeparatorWithFrameIndex() {
            final IllegalArgumentException line = assertThrows(IllegalArgumentException.class,
                    () -> new Spinner.Frames(List.of("a\u2028"), Duration.ofMillis(1)));
            final IllegalArgumentException paragraph = assertThrows(IllegalArgumentException.class,
                    () -> new Spinner.Frames(List.of("ok", "\u2029"), Duration.ofMillis(1)));
            assertEquals("frame 0 text contains a line or paragraph separator at index 1", line.getMessage());
            assertEquals("frame 1 text contains a line or paragraph separator at index 0", paragraph.getMessage());
        }

        @Test
        void copiesInputList() {
            final List<String> input = new ArrayList<>(List.of("a", "b"));
            final Spinner.Frames frames = new Spinner.Frames(input, Duration.ofMillis(1));
            input.add("c");
            input.set(0, "z");
            assertEquals(List.of("a", "b"), frames.frames());
        }

        @Test
        void framesAreUnmodifiable() {
            final Spinner.Frames frames = new Spinner.Frames(new ArrayList<>(List.of("a")), Duration.ofMillis(1));
            assertThrows(UnsupportedOperationException.class, () -> frames.frames().add("b"));
        }

        @Test
        void allowsEmptyFrame() {
            final Spinner.Frames frames = new Spinner.Frames(List.of(""), Duration.ofMillis(1));
            assertEquals(0, frames.width());
        }

        @Test
        void widthIsWidestFrame() {
            assertEquals(2, new Spinner.Frames(List.of("a", GLOBE, ""), Duration.ofMillis(1)).width());
        }
    }

    @Nested
    class ConstructionTests {

        @Test
        void defaultConstructorUsesDots() {
            assertSame(Spinner.Frames.DOTS, new Spinner().frames());
        }

        @Test
        void rejectsNullFrames() {
            final NullPointerException thrown = assertThrows(NullPointerException.class, () -> new Spinner(null));
            assertEquals("frames", thrown.getMessage());
        }

        @Test
        void initialState() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            assertEquals(0, spinner.frameIndex());
            assertEquals("-", spinner.frame());
            assertFalse(spinner.isRunning());
            assertFalse(spinner.isSuspended());
            assertFalse(spinner.isAnimating());
            assertFalse(spinner.isTransitioning());
            assertEquals(Optional.empty(), spinner.style());
        }
    }

    @Nested
    class LifecycleTests {

        @Test
        void startReturnsAlignedTickAtInterval() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd.Tick tick = tickOf(spinner.start());
            assertTrue(tick.aligned());
            assertEquals(Duration.ofMillis(130), tick.delay());
        }

        @Test
        void startSetsRunningAndAnimating() {
            final Spinner spinner = new Spinner();
            final Cmd ignored = spinner.start();
            assertTrue(spinner.isRunning());
            assertFalse(spinner.isSuspended());
            assertTrue(spinner.isAnimating());
        }

        @Test
        void acceptedTickAdvancesAndReschedules() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd first = spinner.start();
            final Cmd.Tick next = tickOf(commandOf(spinner.handle(fire(first))));
            assertTrue(next.aligned());
            assertEquals(Duration.ofMillis(130), next.delay());
            assertEquals(1, spinner.frameIndex());
            assertEquals("\\", spinner.frame());
        }

        @Test
        void framesWrapAround() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            Cmd current = spinner.start();
            final List<Integer> seen = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                current = advance(spinner, current, T0.plusMillis(130L * i));
                seen.add(spinner.frameIndex());
            }
            assertEquals(List.of(1, 2, 3, 0, 1), seen);
        }

        @Test
        void singleFrameStaysAtZeroButKeepsTicking() {
            final Spinner spinner = spinner(Duration.ofMillis(50), "*");
            Cmd current = spinner.start();
            for (int i = 0; i < 3; i++) {
                current = advance(spinner, current, T0.plusMillis(50L * i));
                assertEquals(0, spinner.frameIndex());
            }
        }

        @Test
        void stopSwallowsInFlightTick() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd first = spinner.start();
            spinner.stop();
            final DispatchResult result = spinner.handle(fire(first));
            assertEquals(Cmd.none(), commandOf(result));
            assertEquals(0, spinner.frameIndex());
            assertFalse(spinner.isRunning());
        }

        @Test
        void stopThenStartLeavesOneChain() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd old = spinner.start();
            spinner.stop();
            final Cmd fresh = spinner.start();
            assertEquals(Cmd.none(), commandOf(spinner.handle(fire(old))));
            assertEquals(0, spinner.frameIndex());
            final Cmd next = commandOf(spinner.handle(fire(fresh)));
            assertEquals(1, ticks(next).size());
            assertEquals(1, spinner.frameIndex());
        }

        @Test
        void startTwiceDoesNotDoubleSpeed() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd first = spinner.start();
            final Cmd second = spinner.start();
            assertEquals(1, ticks(commandOf(spinner.handle(fire(second)))).size());
            assertEquals(Cmd.none(), commandOf(spinner.handle(fire(first))));
            assertEquals(1, spinner.frameIndex());
        }

        @Test
        void duplicateDeliveryIsStale() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Msg tick = fire(spinner.start());
            assertEquals(1, ticks(commandOf(spinner.handle(tick))).size());
            assertEquals(Cmd.none(), commandOf(spinner.handle(tick)));
            assertEquals(1, spinner.frameIndex());
        }

        @Test
        void tickFunctionAppliedAfterStopIsStale() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd first = spinner.start();
            final Cmd second = advance(spinner, first, T0);
            spinner.stop();
            final Cmd third = spinner.start();
            final Msg late = fire(second, T0.plusMillis(130));
            assertEquals(Cmd.none(), commandOf(spinner.handle(late)));
            assertEquals(1, spinner.frameIndex());
            assertEquals(1, ticks(commandOf(spinner.handle(fire(third, T0.plusMillis(130))))).size());
            assertEquals(2, spinner.frameIndex());
        }

        @Test
        void foreignTickIsIgnored() {
            final Spinner a = new Spinner(Spinner.Frames.LINE);
            final Spinner b = new Spinner(Spinner.Frames.LINE);
            assertEquals(1, ticks(a.start()).size());
            final Cmd tickB = b.start();
            assertSame(DispatchResult.ignored(), a.handle(fire(tickB)));
            assertEquals(0, a.frameIndex());
            assertEquals(1, ticks(commandOf(b.handle(fire(tickB)))).size());
            assertEquals(1, b.frameIndex());
        }

        @Test
        void nonTickMessagesAreIgnored() {
            final Spinner spinner = new Spinner();
            final Cmd ignored = spinner.start();
            final Msg key = new Msg.Input(new KeyEvent.CharKey('a', Modifiers.NONE));
            assertSame(DispatchResult.ignored(), spinner.handle(key));
            assertSame(DispatchResult.ignored(), spinner.handle(new Msg.Input(new ResizeEvent(80, 24))));
            assertSame(DispatchResult.ignored(), spinner.handle(new Ping()));
            assertEquals(0, spinner.frameIndex());
        }

        @Test
        void suspendAndResume() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd second = advance(spinner, spinner.start(), T0);
            spinner.suspend();
            assertTrue(spinner.isRunning());
            assertTrue(spinner.isSuspended());
            assertFalse(spinner.isAnimating());
            assertEquals(Cmd.none(), commandOf(spinner.handle(fire(second))));
            assertEquals(1, spinner.frameIndex());
            final Cmd resumed = spinner.resume();
            assertFalse(spinner.isSuspended());
            assertTrue(spinner.isAnimating());
            final Cmd.Tick tick = tickOf(resumed);
            assertTrue(tick.aligned());
            assertEquals(Duration.ofMillis(130), tick.delay());
            assertEquals(1, ticks(commandOf(spinner.handle(fire(resumed)))).size());
            assertEquals(2, spinner.frameIndex());
        }

        @Test
        void resumeWhileStoppedReturnsNone() {
            final Spinner spinner = new Spinner();
            spinner.suspend();
            assertEquals(Cmd.none(), spinner.resume());
            assertFalse(spinner.isAnimating());
            assertEquals(Cmd.none(), new Spinner().resume());
        }

        @Test
        void startWhileSuspendedWaitsForResume() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            spinner.suspend();
            assertEquals(Cmd.none(), spinner.start());
            assertTrue(spinner.isRunning());
            assertFalse(spinner.isAnimating());
            final Cmd resumed = spinner.resume();
            assertEquals(1, ticks(commandOf(spinner.handle(fire(resumed)))).size());
            assertEquals(1, spinner.frameIndex());
        }

        @Test
        void resumeWhileAnimatingReplacesChain() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd first = spinner.start();
            final Cmd resumed = spinner.resume();
            assertTrue(spinner.isAnimating());
            assertEquals(Cmd.none(), commandOf(spinner.handle(fire(first))));
            assertEquals(0, spinner.frameIndex());
            assertEquals(1, ticks(commandOf(spinner.handle(fire(resumed)))).size());
            assertEquals(1, spinner.frameIndex());
        }

        @Test
        void stopWhileSuspendedThenResumeStaysStopped() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd first = spinner.start();
            spinner.suspend();
            spinner.stop();
            assertTrue(spinner.isSuspended());
            assertEquals(Cmd.none(), spinner.resume());
            assertFalse(spinner.isSuspended());
            assertFalse(spinner.isRunning());
            assertFalse(spinner.isAnimating());
            assertEquals(Cmd.none(), commandOf(spinner.handle(fire(first))));
            assertEquals(0, spinner.frameIndex());
        }

        @Test
        void stopAndStartWhileSuspendedStaysPaused() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd first = spinner.start();
            spinner.suspend();
            spinner.stop();
            assertTrue(spinner.isSuspended());
            assertEquals(Cmd.none(), spinner.start());
            assertTrue(spinner.isRunning());
            assertTrue(spinner.isSuspended());
            assertFalse(spinner.isAnimating());
            assertEquals(Cmd.none(), commandOf(spinner.handle(fire(first))));
            assertEquals(0, spinner.frameIndex());
            final Cmd resumed = spinner.resume();
            assertEquals(1, ticks(commandOf(spinner.handle(fire(resumed)))).size());
            assertEquals(1, spinner.frameIndex());
        }

        @Test
        void stopThenResumeEndsSuspensionForNextStart() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd ignored = spinner.start();
            spinner.suspend();
            spinner.stop();
            assertEquals(Cmd.none(), spinner.resume());
            assertFalse(spinner.isSuspended());
            final Cmd restarted = spinner.start();
            assertTrue(spinner.isAnimating());
            assertEquals(1, ticks(commandOf(spinner.handle(fire(restarted)))).size());
        }

        @Test
        void stopIsIdempotent() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd first = spinner.start();
            spinner.stop();
            spinner.stop();
            assertFalse(spinner.isRunning());
            assertEquals(Cmd.none(), commandOf(spinner.handle(fire(first))));
            final Cmd fresh = spinner.start();
            assertEquals(1, ticks(commandOf(spinner.handle(fire(fresh)))).size());
        }

        @Test
        void suspendIsIdempotent() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd first = spinner.start();
            spinner.suspend();
            spinner.suspend();
            assertTrue(spinner.isSuspended());
            assertEquals(Cmd.none(), commandOf(spinner.handle(fire(first))));
            final Cmd resumed = spinner.resume();
            assertEquals(1, ticks(commandOf(spinner.handle(fire(resumed)))).size());
        }

        @Test
        void startDoesNotResetFrame() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd second = advance(spinner, spinner.start(), T0);
            final Cmd third = advance(spinner, second, T0.plusMillis(130));
            spinner.stop();
            final Cmd restarted = spinner.start();
            assertEquals(2, spinner.frameIndex());
            assertEquals("|", spinner.frame());
            assertEquals(1, ticks(restarted).size());
            assertEquals(Cmd.none(), commandOf(spinner.handle(fire(third))));
        }

        @Test
        void handleRejectsNull() {
            final NullPointerException thrown = assertThrows(NullPointerException.class,
                    () -> new Spinner().handle(null));
            assertEquals("msg", thrown.getMessage());
        }
    }

    @Nested
    class TransitionTests {

        @Test
        void defaultStyleIsThemeAccent() {
            final Spinner spinner = new Spinner();
            assertEquals(Theme.dark().baseStyle().withForeground(Theme.dark().accent()), spinner.currentStyle(THEME));
            assertEquals(ACCENT, spinner.currentStyle(THEME));
            final Theme light = Theme.light();
            assertEquals(light.baseStyle().withForeground(light.accent()), spinner.currentStyle(light));
        }

        @Test
        void currentStyleRejectsNull() {
            final NullPointerException thrown = assertThrows(NullPointerException.class,
                    () -> new Spinner().currentStyle(null));
            assertEquals("theme", thrown.getMessage());
        }

        @Test
        void setStyleIsImmediate() {
            final Spinner spinner = new Spinner();
            final Style red = fg(200, 0, 0);
            spinner.setStyle(red);
            assertEquals(Optional.of(red), spinner.style());
            assertEquals(red, spinner.currentStyle(THEME));
            assertThrows(NullPointerException.class, () -> spinner.setStyle(null));
        }

        @Test
        void setStyleCancelsTransition() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            spinner.setStyle(fg(0, 0, 0));
            final Cmd first = spinner.start();
            spinner.transitionTo(fg(200, 0, 0), Duration.ofMillis(400));
            final Cmd ignored = advance(spinner, first, T0);
            assertTrue(spinner.isTransitioning());
            spinner.setStyle(fg(0, 0, 200));
            assertFalse(spinner.isTransitioning());
            assertEquals(fg(0, 0, 200), spinner.currentStyle(THEME));
        }

        @Test
        void transitionWhileStoppedIsImmediate() {
            final Spinner spinner = new Spinner();
            spinner.transitionTo(fg(200, 0, 0), Duration.ofMillis(400));
            assertFalse(spinner.isTransitioning());
            assertEquals(Optional.of(fg(200, 0, 0)), spinner.style());
            assertEquals(fg(200, 0, 0), spinner.currentStyle(THEME));
        }

        @Test
        void transitionWhileSuspendedIsImmediate() {
            final Spinner spinner = new Spinner();
            final Cmd ignored = spinner.start();
            spinner.suspend();
            spinner.transitionTo(fg(200, 0, 0), Duration.ofMillis(400));
            assertFalse(spinner.isTransitioning());
            assertEquals(fg(200, 0, 0), spinner.currentStyle(THEME));
        }

        @Test
        void zeroDurationIsImmediate() {
            final Spinner spinner = new Spinner();
            final Cmd ignored = spinner.start();
            spinner.transitionTo(fg(200, 0, 0), Duration.ZERO);
            assertFalse(spinner.isTransitioning());
            assertEquals(fg(200, 0, 0), spinner.currentStyle(THEME));
        }

        @Test
        void rejectsNegativeDuration() {
            final Spinner spinner = new Spinner();
            final IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> spinner.transitionTo(fg(1, 1, 1), Duration.ofMillis(-1)));
            assertEquals("duration must not be negative: PT-0.001S", thrown.getMessage());
            assertEquals(Optional.empty(), spinner.style());
        }

        @Test
        void rejectsTooLongDuration() {
            final Spinner spinner = new Spinner();
            final IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> spinner.transitionTo(fg(1, 1, 1), Duration.ofNanos(Long.MAX_VALUE).plusNanos(1)));
            assertEquals("duration must be at most PT2562047H47M16.854775807S: PT2562047H47M16.854775808S",
                    thrown.getMessage());
        }

        @Test
        void acceptsMaximumDuration() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            spinner.setStyle(fg(0, 0, 0));
            final Cmd first = spinner.start();
            spinner.transitionTo(fg(200, 0, 0), Duration.ofNanos(Long.MAX_VALUE));
            assertTrue(spinner.isTransitioning());
            final Cmd ignored = advance(spinner, first, T0);
            assertTrue(spinner.isTransitioning());
            assertEquals(fg(0, 0, 0), spinner.currentStyle(THEME));
        }

        @Test
        void rejectsNullArguments() {
            final Spinner spinner = new Spinner();
            assertEquals("target", assertThrows(NullPointerException.class,
                    () -> spinner.transitionTo(null, null)).getMessage());
            assertEquals("duration", assertThrows(NullPointerException.class,
                    () -> spinner.transitionTo(fg(1, 1, 1), null)).getMessage());
        }

        @Test
        void progressAnchorsOnFirstTick() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            spinner.setStyle(fg(0, 0, 0));
            Cmd current = spinner.start();
            spinner.transitionTo(fg(200, 100, 40), Duration.ofMillis(400));
            current = advance(spinner, current, T0);
            assertEquals(fg(50, 25, 10), spinner.currentStyle(THEME));
            current = advance(spinner, current, T0.plusMillis(100));
            assertEquals(fg(100, 50, 20), spinner.currentStyle(THEME));
            current = advance(spinner, current, T0.plusMillis(200));
            assertEquals(fg(150, 75, 30), spinner.currentStyle(THEME));
            assertTrue(spinner.isTransitioning());
            final Cmd ignored = advance(spinner, current, T0.plusMillis(300));
            assertFalse(spinner.isTransitioning());
            assertEquals(fg(200, 100, 40), spinner.currentStyle(THEME));
            assertEquals(Optional.of(fg(200, 100, 40)), spinner.style());
        }

        @Test
        void startStyleShownBeforeFirstTick() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            spinner.setStyle(fg(0, 0, 0));
            final Cmd ignored = spinner.start();
            spinner.transitionTo(fg(200, 100, 40), Duration.ofMillis(400));
            assertTrue(spinner.isTransitioning());
            assertEquals(Optional.of(fg(200, 100, 40)), spinner.style());
            assertEquals(fg(0, 0, 0), spinner.currentStyle(THEME));
        }

        @Test
        void lateTickFinishesTransition() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            spinner.setStyle(fg(0, 0, 0));
            Cmd current = spinner.start();
            spinner.transitionTo(fg(200, 0, 0), Duration.ofMillis(400));
            current = advance(spinner, current, T0);
            assertTrue(spinner.isTransitioning());
            final Cmd ignored = advance(spinner, current, T0.plusMillis(1000));
            assertFalse(spinner.isTransitioning());
            assertEquals(fg(200, 0, 0), spinner.currentStyle(THEME));
        }

        @Test
        void clockSteppingBackHoldsProgress() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            spinner.setStyle(fg(0, 0, 0));
            Cmd current = spinner.start();
            spinner.transitionTo(fg(200, 100, 40), Duration.ofMillis(400));
            current = advance(spinner, current, T0);
            assertEquals(fg(50, 25, 10), spinner.currentStyle(THEME));
            final Instant back = T0.minusSeconds(5);
            current = advance(spinner, current, back);
            assertTrue(spinner.isTransitioning());
            assertEquals(fg(50, 25, 10), spinner.currentStyle(THEME));
            final Cmd ignored = advance(spinner, current, back.plusMillis(100));
            assertEquals(fg(100, 50, 20), spinner.currentStyle(THEME));
        }

        @Test
        void clockSteppingBackContinuesOnTheNewTimeLine() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            spinner.setStyle(fg(0, 0, 0));
            Cmd current = spinner.start();
            spinner.transitionTo(fg(200, 0, 0), Duration.ofMillis(400));
            current = advance(spinner, current, T0);
            current = advance(spinner, current, T0.plusMillis(100));
            assertEquals(fg(100, 0, 0), spinner.currentStyle(THEME));
            final Instant back = T0.minusSeconds(3600);
            current = advance(spinner, current, back);
            assertEquals(fg(100, 0, 0), spinner.currentStyle(THEME));
            current = advance(spinner, current, back.plusMillis(100));
            assertEquals(fg(150, 0, 0), spinner.currentStyle(THEME));
            assertTrue(spinner.isTransitioning());
            final Cmd ignored = advance(spinner, current, back.plusMillis(200));
            assertFalse(spinner.isTransitioning());
            assertEquals(fg(200, 0, 0), spinner.currentStyle(THEME));
        }

        @Test
        void retargetFromShownStyle() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            spinner.setStyle(fg(0, 0, 0));
            Cmd current = spinner.start();
            spinner.transitionTo(fg(200, 0, 0), Duration.ofMillis(200));
            current = advance(spinner, current, T0);
            assertEquals(fg(100, 0, 0), spinner.currentStyle(THEME));
            spinner.transitionTo(fg(0, 0, 200), Duration.ofMillis(200));
            assertTrue(spinner.isTransitioning());
            assertEquals(Optional.of(fg(0, 0, 200)), spinner.style());
            assertEquals(fg(100, 0, 0), spinner.currentStyle(THEME));
            final Cmd ignored = advance(spinner, current, T0.plusMillis(100));
            assertEquals(fg(50, 0, 100), spinner.currentStyle(THEME));
        }

        @Test
        void retargetFromThemeDefaultUsesNearerEnd() {
            final Spinner early = spinner(Duration.ofMillis(100), "*");
            final Cmd current = early.start();
            early.transitionTo(fg(200, 0, 0), Duration.ofMillis(400));
            advance(early, current, T0);
            early.transitionTo(fg(0, 0, 200), Duration.ofMillis(400));
            assertEquals(ACCENT, early.currentStyle(THEME));

            final Spinner late = spinner(Duration.ofMillis(100), "*");
            final Cmd other = late.start();
            late.transitionTo(fg(200, 0, 0), Duration.ofMillis(200));
            advance(late, other, T0);
            late.transitionTo(fg(0, 0, 200), Duration.ofMillis(200));
            assertEquals(fg(200, 0, 0), late.currentStyle(THEME));
            assertTrue(late.isTransitioning());
        }

        @Test
        void nonRgbColorSwitchesAtEnd() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            final Style indexed = Style.of(Color.indexed(1), BACKGROUND);
            final Style white = Style.of(Color.rgb(255, 255, 255), BACKGROUND);
            spinner.setStyle(indexed);
            Cmd current = spinner.start();
            spinner.transitionTo(white, Duration.ofMillis(300));
            current = advance(spinner, current, T0);
            assertEquals(indexed, spinner.currentStyle(THEME));
            current = advance(spinner, current, T0.plusMillis(100));
            assertEquals(indexed, spinner.currentStyle(THEME));
            final Cmd ignored = advance(spinner, current, T0.plusMillis(200));
            assertEquals(white, spinner.currentStyle(THEME));
        }

        @Test
        void attributesSwitchAtEnd() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            spinner.setStyle(fg(0, 0, 0));
            Cmd current = spinner.start();
            spinner.transitionTo(fg(200, 0, 0).withBold(true).withItalic(true), Duration.ofMillis(200));
            current = advance(spinner, current, T0);
            assertEquals(fg(100, 0, 0), spinner.currentStyle(THEME));
            final Cmd ignored = advance(spinner, current, T0.plusMillis(100));
            assertEquals(fg(200, 0, 0).withBold(true).withItalic(true), spinner.currentStyle(THEME));
        }

        @Test
        void stopFinishesTransition() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            spinner.setStyle(fg(0, 0, 0));
            final Cmd first = spinner.start();
            spinner.transitionTo(fg(200, 0, 0), Duration.ofMillis(400));
            final Cmd ignored = advance(spinner, first, T0);
            spinner.stop();
            assertFalse(spinner.isTransitioning());
            assertEquals(Optional.of(fg(200, 0, 0)), spinner.style());
            assertEquals(fg(200, 0, 0), spinner.currentStyle(THEME));
        }

        @Test
        void suspendFinishesTransition() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            spinner.setStyle(fg(0, 0, 0));
            final Cmd first = spinner.start();
            spinner.transitionTo(fg(200, 0, 0), Duration.ofMillis(400));
            final Cmd ignored = advance(spinner, first, T0);
            spinner.suspend();
            assertFalse(spinner.isTransitioning());
            assertEquals(fg(200, 0, 0), spinner.currentStyle(THEME));
        }

        @Test
        void blendIsFromTargetBackground() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            spinner.setStyle(Style.of(Color.rgb(0, 0, 0), Color.rgb(0, 0, 0)));
            final Cmd first = spinner.start();
            spinner.transitionTo(Style.of(Color.rgb(0, 0, 0), Color.rgb(100, 200, 40)), Duration.ofMillis(400));
            final Cmd ignored = advance(spinner, first, T0);
            assertEquals(Style.of(Color.rgb(0, 0, 0), Color.rgb(25, 50, 10)), spinner.currentStyle(THEME));
        }
    }

    @Nested
    class RenderTests {

        @Test
        void rendersCurrentFrameInCurrentStyle() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final ScreenBuffer screen = filled(5, 1);
            spinner.render(screen, new Region(1, 0, 1, 1), THEME);
            assertEquals(new Cell("-", ACCENT), screen.get(1, 0));
            assertEquals(new Cell("x", Style.DEFAULT), screen.get(0, 0));
            assertEquals(new Cell("x", Style.DEFAULT), screen.get(2, 0));
            spinner.setStyle(fg(1, 2, 3));
            final Cmd ignored = advance(spinner, spinner.start(), T0);
            spinner.render(screen, new Region(1, 0, 1, 1), THEME);
            assertEquals(new Cell("\\", fg(1, 2, 3)), screen.get(1, 0));
        }

        @Test
        void fillsWholeRegionWithBaseStyle() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final ScreenBuffer screen = filled(5, 3);
            spinner.render(screen, new Region(1, 0, 3, 2), THEME);
            assertEquals(new Cell("-", ACCENT), screen.get(1, 0));
            assertEquals(new Cell(" ", BASE), screen.get(2, 0));
            assertEquals(new Cell(" ", BASE), screen.get(3, 0));
            assertEquals(new Cell(" ", BASE), screen.get(1, 1));
            assertEquals(new Cell(" ", BASE), screen.get(2, 1));
            assertEquals(new Cell(" ", BASE), screen.get(3, 1));
            assertEquals(new Cell("x", Style.DEFAULT), screen.get(0, 0));
            assertEquals(new Cell("x", Style.DEFAULT), screen.get(4, 1));
            assertEquals(new Cell("x", Style.DEFAULT), screen.get(1, 2));
        }

        @Test
        void emptyRegionDrawsNothing() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final ScreenBuffer screen = filled(4, 2);
            final Frame before = screen.toFrame();
            spinner.render(screen, new Region(1, 0, 0, 2), THEME);
            spinner.render(screen, new Region(1, 0, 3, 0), THEME);
            assertEquals(before, screen.toFrame());
        }

        @Test
        void clipsAtRegionEdge() {
            final Spinner spinner = new Spinner(Spinner.Frames.ELLIPSIS);
            final Cmd second = advance(spinner, spinner.start(), T0);
            final Cmd ignored = advance(spinner, second, T0.plusMillis(400));
            assertEquals("...", spinner.frame());
            final ScreenBuffer screen = filled(5, 1);
            spinner.render(screen, new Region(0, 0, 2, 1), THEME);
            assertEquals(new Cell(".", ACCENT), screen.get(0, 0));
            assertEquals(new Cell(".", ACCENT), screen.get(1, 0));
            assertEquals(new Cell("x", Style.DEFAULT), screen.get(2, 0));
            final ScreenBuffer first = filled(5, 1);
            final Spinner fresh = new Spinner(Spinner.Frames.ELLIPSIS);
            fresh.render(first, new Region(1, 0, 2, 1), THEME);
            assertEquals(new Cell(".", ACCENT), first.get(1, 0));
            assertEquals(new Cell(" ", ACCENT), first.get(2, 0));
            assertEquals(new Cell("x", Style.DEFAULT), first.get(3, 0));
        }

        @Test
        void wideClusterCutByRegionEdgeIsNotDrawn() {
            final Spinner spinner = spinner(Duration.ofMillis(100), GLOBE);
            final ScreenBuffer screen = filled(3, 1);
            spinner.render(screen, new Region(0, 0, 1, 1), THEME);
            assertEquals(new Cell(" ", BASE), screen.get(0, 0));
            assertEquals(new Cell("x", Style.DEFAULT), screen.get(1, 0));
            spinner.render(screen, new Region(0, 0, 2, 1), THEME);
            assertEquals(new Cell(GLOBE, ACCENT), screen.get(0, 0));
            assertTrue(screen.get(1, 0).isContinuation());
            assertEquals(new Cell("x", Style.DEFAULT), screen.get(2, 0));
        }

        @Test
        void emptyFrameDrawsOnlyFill() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "", "*");
            final ScreenBuffer screen = filled(4, 1);
            spinner.render(screen, new Region(1, 0, 2, 1), THEME);
            assertEquals(new Cell(" ", BASE), screen.get(1, 0));
            assertEquals(new Cell(" ", BASE), screen.get(2, 0));
            assertEquals(new Cell("x", Style.DEFAULT), screen.get(3, 0));
        }

        @Test
        void regionPartlyOutsideBufferDoesNotThrow() {
            final Spinner spinner = new Spinner(Spinner.Frames.ELLIPSIS);
            final ScreenBuffer screen = filled(2, 1);
            spinner.render(screen, new Region(1, 0, 3, 2), THEME);
            assertEquals(new Cell("x", Style.DEFAULT), screen.get(0, 0));
            assertEquals(new Cell(".", ACCENT), screen.get(1, 0));
            spinner.render(screen, new Region(5, 5, 3, 1), THEME);
            assertEquals(new Cell(".", ACCENT), screen.get(1, 0));
        }

        @Test
        void neverTouchesCursor() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final ScreenBuffer placed = filled(5, 1);
            placed.setCursor(new Position(4, 0));
            spinner.render(placed, new Region(0, 0, 5, 1), THEME);
            assertEquals(Optional.of(new Position(4, 0)), placed.cursor());
            final ScreenBuffer hidden = filled(5, 1);
            spinner.render(hidden, new Region(0, 0, 5, 1), THEME);
            assertEquals(Optional.empty(), hidden.cursor());
        }

        @Test
        void stoppedSpinnerStillRendersFrame() {
            final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            final Cmd ignored = advance(spinner, spinner.start(), T0);
            spinner.stop();
            final ScreenBuffer screen = filled(1, 1);
            spinner.render(screen, new Region(0, 0, 1, 1), THEME);
            assertEquals(new Cell("\\", ACCENT), screen.get(0, 0));
        }

        @Test
        void renderTwiceIsStable() {
            final Spinner spinner = new Spinner(Spinner.Frames.ELLIPSIS);
            final ScreenBuffer screen = filled(6, 2);
            spinner.render(screen, new Region(1, 0, 4, 2), THEME);
            final Frame once = screen.toFrame();
            spinner.render(screen, new Region(1, 0, 4, 2), THEME);
            assertEquals(once, screen.toFrame());
            assertEquals(0, spinner.frameIndex());
        }

        @Test
        void renderRejectsNullsInOrder() {
            final Spinner spinner = new Spinner();
            final ScreenBuffer screen = new ScreenBuffer(1, 1);
            final Region region = new Region(0, 0, 1, 1);
            assertEquals("screen", assertThrows(NullPointerException.class,
                    () -> spinner.render(null, null, null)).getMessage());
            assertEquals("region", assertThrows(NullPointerException.class,
                    () -> spinner.render(screen, null, null)).getMessage());
            assertEquals("theme", assertThrows(NullPointerException.class,
                    () -> spinner.render(screen, region, null)).getMessage());
        }

        @Test
        void renderUsesTransitionBlend() {
            final Spinner spinner = spinner(Duration.ofMillis(100), "*");
            spinner.setStyle(fg(0, 0, 0));
            final Cmd first = spinner.start();
            spinner.transitionTo(fg(200, 100, 40), Duration.ofMillis(400));
            final Cmd ignored = advance(spinner, first, T0);
            final ScreenBuffer screen = filled(2, 1);
            spinner.render(screen, new Region(0, 0, 2, 1), THEME);
            assertEquals(new Cell("*", fg(50, 25, 10)), screen.get(0, 0));
            assertEquals(new Cell(" ", BASE), screen.get(1, 0));
        }
    }

    @Nested
    class ViewStackTests {

        // A view wired as the class documentation shows; with fullWiring false it only starts the
        // spinner on enter, so it keeps turning while covered and does not stop on exit.
        private static final class SpinnerView implements View {

            @NotNull
            private final Spinner spinner = new Spinner(Spinner.Frames.LINE);
            private final boolean fullWiring;

            private SpinnerView(final boolean fullWiring) {
                this.fullWiring = fullWiring;
            }

            @Override
            @NotNull
            public Cmd onEnter(@NotNull final ViewContext context) {
                return this.spinner.start();
            }

            @Override
            @NotNull
            public Cmd onSuspend() {
                if (this.fullWiring) {
                    this.spinner.suspend();
                }
                return Cmd.none();
            }

            @Override
            @NotNull
            public Cmd onResume() {
                return this.fullWiring ? this.spinner.resume() : Cmd.none();
            }

            @Override
            @NotNull
            public Cmd onExit() {
                if (this.fullWiring) {
                    this.spinner.stop();
                    return this.spinner.resume();
                }
                return Cmd.none();
            }

            @Override
            @NotNull
            public DispatchResult handle(@NotNull final Msg msg) {
                if (msg instanceof Restart) {
                    this.spinner.stop();
                    return DispatchResult.consumed(this.spinner.start());
                }
                return this.spinner.handle(msg);
            }

            @Override
            public void render(@NotNull final ScreenBuffer screen) {
            }
        }

        private record Restart() implements Msg {
        }

        private static final class RecordingView implements View {

            @NotNull
            private final List<Msg> received = new ArrayList<>();

            @Override
            @NotNull
            public DispatchResult handle(@NotNull final Msg msg) {
                this.received.add(msg);
                return DispatchResult.ignored();
            }

            @Override
            public void render(@NotNull final ScreenBuffer screen) {
            }
        }

        @NotNull
        private final ViewStack stack = new ViewStack();

        @Test
        void initStartsTickChain() {
            final SpinnerView view = new SpinnerView(true);
            this.stack.push(view);
            final List<Cmd.Tick> started = ticks(this.stack.init());
            assertEquals(1, started.size());
            assertTrue(started.getFirst().aligned());
            assertTrue(view.spinner.isAnimating());
        }

        @Test
        void tickReachesOwningViewAndIsConsumed() {
            final RecordingView base = new RecordingView();
            final SpinnerView view = new SpinnerView(false);
            final RecordingView above = new RecordingView();
            this.stack.push(base);
            this.stack.push(view);
            final Cmd started = this.stack.init();
            this.stack.push(above);
            final Msg tick = fire(ticks(started).getFirst());
            assertEquals(1, ticks(this.stack.update(tick)).size());
            assertEquals(1, view.spinner.frameIndex());
            assertEquals(List.of(tick), above.received);
            assertEquals(List.of(), base.received);
        }

        @Test
        void pushSuspendsAndStaleTickIsSwallowed() {
            final RecordingView base = new RecordingView();
            final SpinnerView view = new SpinnerView(true);
            this.stack.push(base);
            this.stack.push(view);
            final Cmd started = this.stack.init();
            this.stack.push(new RecordingView());
            assertTrue(view.spinner.isSuspended());
            assertEquals(List.of(), ticks(this.stack.update(fire(ticks(started).getFirst()))));
            assertEquals(0, view.spinner.frameIndex());
            assertEquals(List.of(), base.received);
        }

        @Test
        void exitedWhileSuspendedRecoversOnReEntry() {
            final SpinnerView view = new SpinnerView(true);
            this.stack.push(view);
            final Cmd started = this.stack.init();
            assertEquals(1, ticks(started).size());
            this.stack.push(new RecordingView());
            assertTrue(view.spinner.isSuspended());
            assertTrue(this.stack.remove(view));
            assertFalse(view.spinner.isRunning());
            assertFalse(view.spinner.isSuspended());
            this.stack.push(view);
            assertTrue(view.spinner.isAnimating());
            final List<Cmd.Tick> restarted = ticks(this.stack.update(new Ping()));
            assertEquals(1, restarted.size());
            assertEquals(1, ticks(this.stack.update(fire(restarted.getFirst()))).size());
            assertEquals(1, view.spinner.frameIndex());
        }

        @Test
        void restartWhileCoveredStaysPausedUntilUncovered() {
            final SpinnerView view = new SpinnerView(true);
            this.stack.push(view);
            final Cmd started = this.stack.init();
            this.stack.push(new RecordingView());
            assertTrue(view.spinner.isSuspended());
            assertEquals(List.of(), ticks(this.stack.update(new Restart())));
            assertTrue(view.spinner.isRunning());
            assertTrue(view.spinner.isSuspended());
            assertFalse(view.spinner.isAnimating());
            assertEquals(List.of(), ticks(this.stack.update(fire(ticks(started).getFirst()))));
            assertEquals(0, view.spinner.frameIndex());
            this.stack.pop();
            final List<Cmd.Tick> resumed = ticks(this.stack.update(new Ping()));
            assertEquals(1, resumed.size());
            assertEquals(1, ticks(this.stack.update(fire(resumed.getFirst()))).size());
            assertEquals(1, view.spinner.frameIndex());
        }

        @Test
        void popResumesWithNewChain() {
            final SpinnerView view = new SpinnerView(true);
            this.stack.push(view);
            final Cmd started = this.stack.init();
            this.stack.push(new RecordingView());
            this.stack.pop();
            final List<Cmd.Tick> resumed = ticks(this.stack.update(fire(ticks(started).getFirst())));
            assertEquals(0, view.spinner.frameIndex());
            assertEquals(1, resumed.size());
            assertEquals(1, ticks(this.stack.update(fire(resumed.getFirst()))).size());
            assertEquals(1, view.spinner.frameIndex());
        }

        @Test
        void poppedViewTickIsDroppedAndRestartRecovers() {
            final RecordingView base = new RecordingView();
            final SpinnerView view = new SpinnerView(false);
            this.stack.push(base);
            this.stack.push(view);
            final Cmd started = this.stack.init();
            this.stack.pop();
            final Msg orphan = fire(ticks(started).getFirst());
            assertEquals(List.of(), ticks(this.stack.update(orphan)));
            assertEquals(List.of(orphan), base.received);
            assertTrue(view.spinner.isRunning());
            assertEquals(0, view.spinner.frameIndex());
            this.stack.push(view);
            final List<Cmd.Tick> restarted = ticks(this.stack.update(new Ping()));
            assertEquals(1, restarted.size());
            assertEquals(1, ticks(this.stack.update(fire(restarted.getFirst()))).size());
            assertEquals(1, view.spinner.frameIndex());
        }

        @Test
        void twoSpinnersInTwoViewsDoNotStealTicks() {
            final SpinnerView lower = new SpinnerView(false);
            final SpinnerView upper = new SpinnerView(false);
            this.stack.push(lower);
            this.stack.push(upper);
            final List<Cmd.Tick> started = ticks(this.stack.init());
            assertEquals(2, started.size());
            assertEquals(1, ticks(this.stack.update(fire(started.get(0)))).size());
            assertEquals(1, lower.spinner.frameIndex());
            assertEquals(0, upper.spinner.frameIndex());
            assertEquals(1, ticks(this.stack.update(fire(started.get(1)))).size());
            assertEquals(1, lower.spinner.frameIndex());
            assertEquals(1, upper.spinner.frameIndex());
        }
    }

    @Nested
    class TeaViewHostTests {

        private record Bump() implements Msg {
        }

        private static final class SpinnerTea implements TeaView<Integer, Bump> {

            @NotNull
            private final Spinner spinner = new Spinner(Spinner.Frames.LINE);

            @Override
            @NotNull
            public Next<Integer> init(@NotNull final ViewContext context) {
                return Next.of(0, this.spinner.start());
            }

            @Override
            @NotNull
            public Route<Bump> route(@NotNull final Integer model, @NotNull final Msg msg) {
                final DispatchResult spun = this.spinner.handle(msg);
                if (spun.isConsumed()) {
                    return Route.from(spun);
                }
                return msg instanceof Bump bump ? Route.update(bump) : Route.ignore();
            }

            @Override
            @NotNull
            public Next<Integer> update(@NotNull final Integer model, @NotNull final Bump msg) {
                return Next.of(model + 1);
            }

            @Override
            @NotNull
            public Next<Integer> onSuspend(@NotNull final Integer model) {
                this.spinner.suspend();
                return Next.of(model);
            }

            @Override
            @NotNull
            public Next<Integer> onResume(@NotNull final Integer model) {
                return Next.of(model, this.spinner.resume());
            }

            @Override
            @NotNull
            public Cmd onExit(@NotNull final Integer model) {
                this.spinner.stop();
                return this.spinner.resume();
            }

            @Override
            public void render(@NotNull final Integer model, @NotNull final ScreenBuffer screen) {
            }
        }

        @NotNull
        private final ViewStack stack = new ViewStack();

        @Test
        void addressedTickAdvancesSpinner() {
            final SpinnerTea tea = new SpinnerTea();
            final TeaViewHost<Integer, Bump> host = new TeaViewHost<>(tea);
            this.stack.push(host);
            final List<Cmd.Tick> started = ticks(this.stack.init());
            assertEquals(1, started.size());
            final List<Cmd.Tick> next = ticks(this.stack.update(fire(started.getFirst())));
            assertEquals(1, tea.spinner.frameIndex());
            assertEquals(1, next.size());
            assertEquals(1, ticks(this.stack.update(fire(next.getFirst(), T0.plusMillis(130)))).size());
            assertEquals(2, tea.spinner.frameIndex());
            assertEquals(List.of(), ticks(this.stack.update(new Bump())));
            assertEquals(Optional.of(1), host.model());
        }

        @Test
        void suspendAndResumeWireThroughHost() {
            final SpinnerTea tea = new SpinnerTea();
            final TeaViewHost<Integer, Bump> host = new TeaViewHost<>(tea);
            this.stack.push(host);
            final Cmd started = this.stack.init();
            this.stack.push(new ViewStackTests.RecordingView());
            assertTrue(tea.spinner.isSuspended());
            assertEquals(List.of(), ticks(this.stack.update(fire(ticks(started).getFirst()))));
            assertEquals(0, tea.spinner.frameIndex());
            this.stack.pop();
            assertFalse(tea.spinner.isSuspended());
            final List<Cmd.Tick> resumed = ticks(this.stack.update(new Ping()));
            assertEquals(1, resumed.size());
            assertEquals(1, ticks(this.stack.update(fire(resumed.getFirst()))).size());
            assertEquals(1, tea.spinner.frameIndex());
        }

        @Test
        void tickAfterCloseIsDropped() {
            final ViewStackTests.RecordingView base = new ViewStackTests.RecordingView();
            final SpinnerTea tea = new SpinnerTea();
            this.stack.push(base);
            this.stack.push(new TeaViewHost<>(tea));
            final Cmd started = this.stack.init();
            this.stack.pop();
            final Msg orphan = fire(ticks(started).getFirst());
            assertEquals(List.of(), ticks(this.stack.update(orphan)));
            assertEquals(List.of(orphan), base.received);
            assertEquals(0, tea.spinner.frameIndex());
        }

        @Test
        void exitedWhileSuspendedRecoversOnReEntry() {
            final SpinnerTea tea = new SpinnerTea();
            final TeaViewHost<Integer, Bump> host = new TeaViewHost<>(tea);
            this.stack.push(host);
            final Cmd ignored = this.stack.init();
            this.stack.push(new ViewStackTests.RecordingView());
            assertTrue(tea.spinner.isSuspended());
            assertTrue(this.stack.remove(host));
            assertFalse(tea.spinner.isRunning());
            assertFalse(tea.spinner.isSuspended());
            this.stack.push(host);
            assertTrue(tea.spinner.isAnimating());
            final List<Cmd.Tick> restarted = ticks(this.stack.update(new Ping()));
            assertEquals(1, restarted.size());
            assertEquals(1, ticks(this.stack.update(fire(restarted.getFirst()))).size());
            assertEquals(1, tea.spinner.frameIndex());
        }
    }
}
