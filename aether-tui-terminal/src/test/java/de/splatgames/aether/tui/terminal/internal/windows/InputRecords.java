package de.splatgames.aether.tui.terminal.internal.windows;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;

import static java.lang.foreign.ValueLayout.JAVA_INT_UNALIGNED;
import static java.lang.foreign.ValueLayout.JAVA_SHORT_UNALIGNED;

/**
 * Builds synthetic {@code INPUT_RECORD} arrays. Members are written at literal offsets (0, 4, 8, 10,
 * 12, 14, 16 for a key record; 4 and 6 for a window buffer size record, 20 bytes per record), taken
 * from the Windows headers and a C probe, deliberately not from the production layout, so that a
 * wrong production offset cannot cancel itself out in a test.
 */
@ApiStatus.Internal
final class InputRecords {

    static final int SIZE = 20;

    private InputRecords() {
    }

    @NotNull
    static MemorySegment heap(final int count) {
        return MemorySegment.ofArray(new byte[SIZE * count]);
    }

    @NotNull
    static MemorySegment allocate(@NotNull final Arena arena, final int count) {
        return arena.allocate((long) SIZE * count, 4);
    }

    @NotNull
    static MemorySegment keys(@NotNull final Arena arena, @NotNull final char... units) {
        final MemorySegment records = allocate(arena, units.length);
        for (int i = 0; i < units.length; i++) {
            putKey(records, i, true, 1, 0, units[i], 0);
        }
        return records;
    }

    @NotNull
    static MemorySegment heapKeys(@NotNull final char... units) {
        final MemorySegment records = heap(units.length);
        for (int i = 0; i < units.length; i++) {
            putKey(records, i, true, 1, 0, units[i], 0);
        }
        return records;
    }

    static void putKey(@NotNull final MemorySegment records, final int index, final boolean down, final int repeat,
                       final int virtualKey, final char unit, final int controlState) {
        putKeyDown(records, index, down ? 1 : 0, repeat, virtualKey, unit, controlState);
    }

    static void putKeyDown(@NotNull final MemorySegment records, final int index, final int keyDown,
                           final int repeat, final int virtualKey, final char unit, final int controlState) {
        final long base = (long) SIZE * index;
        records.set(JAVA_SHORT_UNALIGNED, base, (short) 0x0001);
        records.set(JAVA_INT_UNALIGNED, base + 4, keyDown);
        records.set(JAVA_SHORT_UNALIGNED, base + 8, (short) repeat);
        records.set(JAVA_SHORT_UNALIGNED, base + 10, (short) virtualKey);
        records.set(JAVA_SHORT_UNALIGNED, base + 12, (short) 0);
        records.set(JAVA_SHORT_UNALIGNED, base + 14, (short) unit);
        records.set(JAVA_INT_UNALIGNED, base + 16, controlState);
    }

    static void putWindowBufferSize(@NotNull final MemorySegment records, final int index, final short x,
                                    final short y) {
        final long base = (long) SIZE * index;
        records.set(JAVA_SHORT_UNALIGNED, base, (short) 0x0004);
        records.set(JAVA_SHORT_UNALIGNED, base + 4, x);
        records.set(JAVA_SHORT_UNALIGNED, base + 6, y);
    }

    static void putEventType(@NotNull final MemorySegment records, final int index, final short type) {
        records.set(JAVA_SHORT_UNALIGNED, (long) SIZE * index, type);
    }
}
