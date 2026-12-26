package de.splatgames.aether.tui.core;

import de.splatgames.aether.tui.input.InputDecoder;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InputReaderTest {

    private static final long MS = 1_000_000L;
    @NotNull
    private static final KeyEvent ESCAPE =
            new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.NONE);

    @NotNull
    private final long[] now = {0L};
    @NotNull
    private final FakeTerminal terminal = new FakeTerminal(new TerminalSize(24, 80));
    @NotNull
    private final List<Object> reported = new ArrayList<>();
    @NotNull
    private final List<Throwable> failures = new ArrayList<>();
    @NotNull
    private final AtomicInteger endOfInput = new AtomicInteger();

    @NotNull
    private InputReader reader(@NotNull final Duration pollInterval, @NotNull final Duration escapeTimeout) {
        return new InputReader(this.terminal, new InputDecoder(escapeTimeout, () -> this.now[0]), pollInterval,
                new TerminalSize(24, 80), this.reported::add, this.reported::add, this.endOfInput::incrementAndGet,
                        this.failures::add);
    }

    @NotNull
    private InputReader reader() {
        return reader(Duration.ofMillis(100), Duration.ofMillis(50));
    }

    @Test
    void constructorRejectsNull() {
        InputDecoder decoder = new InputDecoder();
        Duration poll = Duration.ofMillis(10);
        TerminalSize size = new TerminalSize(1, 1);
        assertThrows(NullPointerException.class,
                () -> new InputReader(null, decoder, poll, size, e -> { }, r -> { }, () -> { }, t -> { }));
        assertThrows(NullPointerException.class,
                () -> new InputReader(this.terminal, null, poll, size, e -> { }, r -> { }, () -> { }, t -> { }));
        assertThrows(NullPointerException.class,
                () -> new InputReader(this.terminal, decoder, null, size, e -> { }, r -> { }, () -> { }, t -> { }));
        assertThrows(NullPointerException.class,
                () -> new InputReader(this.terminal, decoder, poll, null, e -> { }, r -> { }, () -> { }, t -> { }));
        assertThrows(NullPointerException.class,
                () -> new InputReader(this.terminal, decoder, poll, size, null, r -> { }, () -> { }, t -> { }));
        assertThrows(NullPointerException.class,
                () -> new InputReader(this.terminal, decoder, poll, size, e -> { }, null, () -> { }, t -> { }));
        assertThrows(NullPointerException.class,
                () -> new InputReader(this.terminal, decoder, poll, size, e -> { }, r -> { }, null, t -> { }));
        assertThrows(NullPointerException.class,
                () -> new InputReader(this.terminal, decoder, poll, size, e -> { }, r -> { }, () -> { }, null));
    }

    @Test
    void splitEscapeSequenceDecodesOnce() throws IOException {
        InputReader reader = reader();
        this.terminal.queueInput(new byte[] {0x1B, '[', '1', ';'});
        this.terminal.queueInput(new byte[] {'5', 'A'});
        assertTrue(reader.step());
        assertEquals(List.of(), this.reported);
        assertTrue(reader.step());
        assertEquals(List.of(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.UP, Modifiers.CONTROL)), this.reported);
    }

    @Test
    void loneEscapeResolvedAfterTimeout() throws IOException {
        InputReader reader = reader();
        this.terminal.queueInput(new byte[] {0x1B});
        assertTrue(reader.step());
        assertEquals(List.of(), this.reported);
        this.now[0] = 49 * MS;
        this.terminal.queueTimeout();
        assertTrue(reader.step());
        assertEquals(List.of(), this.reported);
        this.now[0] = 50 * MS;
        this.terminal.queueTimeout();
        assertTrue(reader.step());
        assertEquals(List.of(ESCAPE), this.reported);
    }

    @Test
    void readWaitsAtMostPollInterval() throws IOException {
        InputReader reader = reader(Duration.ofMillis(100), Duration.ofMillis(50));
        this.terminal.queueTimeout();
        assertTrue(reader.step());
        this.terminal.queueInput(new byte[] {'x'});
        assertTrue(reader.step());
        assertEquals(List.of(Duration.ofMillis(100), Duration.ofMillis(100)), this.terminal.readTimeouts());

        // A pending sequence whose timeout is further away than the poll interval still waits
        // only the poll interval.
        InputReader shortPoll = reader(Duration.ofMillis(10), Duration.ofMillis(50));
        this.terminal.queueInput(new byte[] {0x1B});
        assertTrue(shortPoll.step());
        this.terminal.queueTimeout();
        assertTrue(shortPoll.step());
        assertEquals(Duration.ofMillis(10), this.terminal.readTimeouts().get(3));
    }

    @Test
    void readWaitsOnlyUntilEscapeTimeout() throws IOException {
        InputReader reader = reader(Duration.ofMillis(100), Duration.ofMillis(50));
        this.terminal.queueInput(new byte[] {0x1B});
        assertTrue(reader.step());
        this.now[0] = 30 * MS;
        this.terminal.queueTimeout();
        assertTrue(reader.step());
        this.now[0] = 80 * MS;
        this.terminal.queueTimeout();
        assertTrue(reader.step());
        assertEquals(List.of(Duration.ofMillis(100), Duration.ofMillis(20), Duration.ZERO),
                this.terminal.readTimeouts());
        assertEquals(List.of(ESCAPE), this.reported);
    }

    @Test
    void readTakesAtMostBufferSize() throws IOException {
        InputReader reader = reader();
        byte[] big = new byte[InputReader.BUFFER_SIZE + 3];
        Arrays.fill(big, (byte) 'z');
        this.terminal.queueInput(big);
        assertTrue(reader.step());
        assertEquals(4096, this.reported.size());
        assertTrue(reader.step());
        assertEquals(4099, this.reported.size());
    }

    @Test
    void zeroReadWithoutPendingYieldsNothing() throws IOException {
        InputReader reader = reader();
        this.terminal.queueTimeout();
        assertTrue(reader.step());
        assertEquals(List.of(), this.reported);
        assertEquals(1, this.terminal.sizeQueries());
    }

    @Test
    void resizeReportedOnChangeOnly() throws IOException {
        InputReader reader = reader();
        this.terminal.queueTimeout();
        assertTrue(reader.step());
        assertEquals(List.of(), this.reported);

        this.terminal.setSize(new TerminalSize(30, 100));
        this.terminal.queueTimeout();
        assertTrue(reader.step());
        assertEquals(List.of(new ResizeEvent(100, 30)), this.reported);

        this.terminal.queueTimeout();
        assertTrue(reader.step());
        assertEquals(List.of(new ResizeEvent(100, 30)), this.reported);

        this.terminal.setSize(new TerminalSize(24, 80));
        this.terminal.queueTimeout();
        assertTrue(reader.step());
        assertEquals(List.of(new ResizeEvent(100, 30), new ResizeEvent(80, 24)), this.reported);
    }

    @Test
    void resizeReportedAfterCycleEvents() throws IOException {
        InputReader reader = reader();
        this.terminal.queueInput(new byte[] {'a', 'b'});
        this.terminal.setSize(new TerminalSize(10, 20));
        assertTrue(reader.step());
        assertEquals(List.of(
                new KeyEvent.CharKey('a', Modifiers.NONE),
                new KeyEvent.CharKey('b', Modifiers.NONE),
                new ResizeEvent(20, 10)), this.reported);
    }

    @Test
    void resizeSwapsRowsAndColumns() throws IOException {
        InputReader reader = reader();
        this.terminal.setSize(new TerminalSize(40, 120));
        this.terminal.queueTimeout();
        assertTrue(reader.step());
        ResizeEvent resize = (ResizeEvent) this.reported.getFirst();
        assertEquals(120, resize.columns());
        assertEquals(40, resize.rows());
    }

    @Test
    void endOfInputReturnsFalseWithoutSizeQuery() throws IOException {
        InputReader reader = reader();
        this.terminal.failSize(new IllegalStateException("terminal is closed"));
        this.terminal.queueInput(new byte[] {0x1B});
        this.terminal.queueEndOfInput();
        assertThrows(IllegalStateException.class, reader::step);
        int queries = this.terminal.sizeQueries();
        assertFalse(reader.step());
        assertEquals(queries, this.terminal.sizeQueries());
        assertEquals(List.of(), this.reported);
    }

    @Test
    void readIOExceptionPropagatesFromStep() {
        InputReader reader = reader();
        IOException failure = new IOException("read failed");
        this.terminal.failRead(failure);
        assertSame(failure, assertThrows(IOException.class, reader::step));
        assertEquals(0, this.terminal.sizeQueries());
    }

    @Test
    void runReportsFailureOnceAndStops() {
        InputReader reader = reader();
        IOException failure = new IOException("read failed");
        this.terminal.failRead(failure);
        reader.run();
        assertEquals(List.of(failure), this.failures);
        assertEquals(1, this.terminal.readTimeouts().size());
        assertEquals(0, this.endOfInput.get());
    }

    @Test
    void runReportsCallbackFailure() {
        IllegalStateException boom = new IllegalStateException("boom");
        InputReader reader = new InputReader(this.terminal, new InputDecoder(Duration.ofMillis(50), () -> this.now[0]),
                Duration.ofMillis(100), new TerminalSize(24, 80),
                event -> {
                    throw boom;
                },
                this.reported::add, this.endOfInput::incrementAndGet, this.failures::add);
        this.terminal.queueInput(new byte[] {'a'});
        reader.run();
        assertEquals(List.of(boom), this.failures);
    }

    @Test
    void runCallsEndOfInput() {
        InputReader reader = reader();
        this.terminal.queueInput(new byte[] {'x'});
        this.terminal.queueTimeout();
        this.terminal.queueEndOfInput();
        reader.run();
        assertEquals(List.of(new KeyEvent.CharKey('x', Modifiers.NONE)), this.reported);
        assertEquals(1, this.endOfInput.get());
        assertEquals(List.of(), this.failures);
        assertEquals(3, this.terminal.readTimeouts().size());
    }

    @Test
    void runStopsAfterRequest() {
        InputReader stopped = reader();
        stopped.requestStop();
        stopped.run();
        assertEquals(0, this.terminal.readTimeouts().size());

        List<InputEvent> events = new ArrayList<>();
        InputReader[] self = new InputReader[1];
        self[0] = new InputReader(this.terminal, new InputDecoder(Duration.ofMillis(50), () -> this.now[0]),
                Duration.ofMillis(100), new TerminalSize(24, 80),
                event -> {
                    events.add(event);
                    self[0].requestStop();
                },
                this.reported::add, this.endOfInput::incrementAndGet, this.failures::add);
        this.terminal.queueInput(new byte[] {'a'});
        this.terminal.queueInput(new byte[] {'b'});
        self[0].run();
        assertEquals(List.of(new KeyEvent.CharKey('a', Modifiers.NONE)), events);
        assertEquals(1, this.terminal.readTimeouts().size());
        assertEquals(0, this.endOfInput.get());
        assertEquals(List.of(), this.failures);
    }

    @Test
    void limitedKeepsPlausibleSizesAndCapsEachDimension() {
        TerminalSize plausible = new TerminalSize(2048, 2048);
        assertSame(plausible, InputReader.limited(plausible));
        assertEquals(new TerminalSize(0, 0), InputReader.limited(new TerminalSize(0, 0)));
        assertEquals(new TerminalSize(2048, 80), InputReader.limited(new TerminalSize(2049, 80)));
        assertEquals(new TerminalSize(24, 2048), InputReader.limited(new TerminalSize(24, 2049)));
        assertEquals(new TerminalSize(2048, 2048),
                InputReader.limited(new TerminalSize(Integer.MAX_VALUE, Integer.MAX_VALUE)));
    }

    @Test
    void sizeChangeIsReportedLimited() throws IOException {
        InputReader reader = reader();
        this.terminal.setSize(new TerminalSize(65535, 65535));
        this.terminal.queueTimeout();
        assertTrue(reader.step());
        assertEquals(List.of(new ResizeEvent(2048, 2048)), this.reported);
    }

    @Test
    void terminalClosedBeforeTheSizeQueryIsEndOfInput() throws IOException {
        InputReader reader = reader();
        this.terminal.queueInput(new byte[] {'a'});
        this.terminal.closeOnNextSizeQuery();
        assertFalse(reader.step());
        assertEquals(List.of(new KeyEvent.CharKey('a', Modifiers.NONE)), this.reported);
    }

    @Test
    void sizeFailureOfAnOpenTerminalIsStillAFailure() {
        InputReader reader = reader();
        IllegalStateException failure = new IllegalStateException("broken");
        this.terminal.failSize(failure);
        this.terminal.queueTimeout();
        assertSame(failure, assertThrows(IllegalStateException.class, reader::step));
    }
}
