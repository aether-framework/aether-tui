package de.splatgames.aether.tui.widgets;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Frame;
import de.splatgames.aether.tui.render.Position;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.widgets.Table.Column;
import de.splatgames.aether.tui.widgets.Table.ColumnWidth;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the column layout, selection, keys, mouse handling and rendering of {@link Table}. Non-ASCII
 * text is written as escapes so that every test input is visible in the source.
 */
class TableTest {

    private static final String HAN = "\u6F22";
    private static final int MAX = Integer.MAX_VALUE;

    @NotNull
    private static final Theme THEME = Theme.dark();
    @NotNull
    private static final Style BASE = THEME.baseStyle();
    @NotNull
    private static final Style HEADER = BASE.withBold(true);
    @NotNull
    private static final Style FOCUSED = BASE.withForeground(THEME.accent()).withReverse(true);
    @NotNull
    private static final Style UNFOCUSED = BASE.withForeground(THEME.accent()).withBold(true);
    @NotNull
    private static final Style MARK = Style.DEFAULT.withItalic(true);

    private record Entry(@NotNull String id, @NotNull String name, @NotNull String state) {
    }

    @NotNull
    private static KeyEvent key(@NotNull final SpecialKeyType type) {
        return new KeyEvent.SpecialKey(type, Modifiers.NONE);
    }

    @NotNull
    private static MouseEvent mouse(@NotNull final MouseEvent.Action action, @NotNull final MouseEvent.Button button,
                                    final int x, final int y) {
        return new MouseEvent(action, button, x, y, Modifiers.NONE);
    }

    @NotNull
    private static MouseEvent press(final int x, final int y) {
        return mouse(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, x, y);
    }

    @NotNull
    private static MouseEvent wheel(@NotNull final MouseEvent.Action action, final int x, final int y) {
        return mouse(action, MouseEvent.Button.NONE, x, y);
    }

    // In a region 12 columns wide these columns are 3, 5 and 2 wide and start at 0, 4 and 10.
    @NotNull
    private static Table<Entry> table() {
        return new Table<>(List.of(
                new Column<>("ID", ColumnWidth.fixed(3), Entry::id),
                new Column<>("Name", ColumnWidth.fill(1), Entry::name),
                new Column<>("St", ColumnWidth.fixed(2), Entry::state)));
    }

    @NotNull
    private static Table<Entry> table(final int rows) {
        Table<Entry> table = table();
        List<Entry> entries = new ArrayList<>();
        for (int index = 0; index < rows; index++) {
            entries.add(new Entry(Integer.toString(index), "row" + index, "ok"));
        }
        table.setRows(entries);
        return table;
    }

    @NotNull
    private static Table<String> single() {
        return new Table<>(List.of(new Column<>("V", ColumnWidth.fill(1), Function.identity())));
    }

    @NotNull
    private static ScreenBuffer marked(final int width, final int height) {
        ScreenBuffer screen = new ScreenBuffer(width, height);
        screen.fill(0, 0, width, height, new Cell("x", MARK));
        return screen;
    }

    @NotNull
    private static String row(@NotNull final ScreenBuffer screen, final int y) {
        return screen.toFrame().rowText(y);
    }

    @NotNull
    private static Cmd consumedCommand(@NotNull final DispatchResult result) {
        assertTrue(result.isConsumed(), "expected a consumed result");
        return ((DispatchResult.Consumed) result).command();
    }

    private static void assertRowStyle(@NotNull final ScreenBuffer screen, final int y, final int from, final int to,
                                       @NotNull final Style style) {
        for (int x = from; x < to; x++) {
            assertEquals(style, screen.get(x, y).style(), "style at " + x + "," + y);
        }
    }

    @NotNull
    private static int[] widths(final int available, @NotNull final ColumnWidth... widths) {
        return Table.columnWidths(List.of(widths), available);
    }

    @Test
    void columnWidthsFixedFillFixed() {
        assertArrayEquals(new int[]{10, 22, 6},
                widths(40, ColumnWidth.fixed(10), ColumnWidth.fill(1), ColumnWidth.fixed(6)));
        assertArrayEquals(new int[]{5}, widths(5, ColumnWidth.fixed(10)));
        assertArrayEquals(new int[]{3}, widths(5, ColumnWidth.fixed(3)));
    }

    @Test
    void columnWidthsWeightedFill() {
        assertArrayEquals(new int[]{3, 6}, widths(10, ColumnWidth.fill(1), ColumnWidth.fill(2)));
        assertArrayEquals(new int[]{6, 10, 20},
                widths(38, ColumnWidth.fixed(6), ColumnWidth.fill(1), ColumnWidth.fill(2)));
    }

    @Test
    void columnWidthsLeftoverToFirstFill() {
        assertArrayEquals(new int[]{4, 3, 3},
                widths(12, ColumnWidth.fill(1), ColumnWidth.fill(1), ColumnWidth.fill(1)));
        assertArrayEquals(new int[]{3, 2, 2, 2},
                widths(12, ColumnWidth.fill(1), ColumnWidth.fixed(2), ColumnWidth.fill(1), ColumnWidth.fill(1)));
        assertArrayEquals(new int[]{6, 11, 21},
                widths(40, ColumnWidth.fixed(6), ColumnWidth.fill(1), ColumnWidth.fill(2)));
    }

    @Test
    void columnWidthsFixedStarveLaterFixed() {
        assertArrayEquals(new int[]{10, 4}, widths(15, ColumnWidth.fixed(10), ColumnWidth.fixed(10)));
        assertArrayEquals(new int[]{10, 0, 0},
                widths(12, ColumnWidth.fixed(10), ColumnWidth.fixed(10), ColumnWidth.fill(1)));
    }

    @Test
    void columnWidthsNarrowerThanGaps() {
        assertArrayEquals(new int[]{0, 0, 0},
                widths(1, ColumnWidth.fixed(4), ColumnWidth.fill(1), ColumnWidth.fixed(4)));
        assertArrayEquals(new int[]{0, 0, 0},
                widths(2, ColumnWidth.fill(1), ColumnWidth.fill(1), ColumnWidth.fill(1)));
        assertArrayEquals(new int[]{1, 0, 0},
                widths(3, ColumnWidth.fill(1), ColumnWidth.fill(1), ColumnWidth.fill(1)));
        assertArrayEquals(new int[]{0, 0}, widths(0, ColumnWidth.fixed(4), ColumnWidth.fill(1)));
        assertArrayEquals(new int[]{0}, widths(0, ColumnWidth.fill(3)));
    }

    @Test
    void columnWidthsHugeWeightsNoOverflow() {
        assertArrayEquals(new int[]{50, 49}, widths(100, ColumnWidth.fill(MAX), ColumnWidth.fill(MAX)));
        assertArrayEquals(new int[]{MAX - 1, 0}, widths(MAX, ColumnWidth.fill(MAX), ColumnWidth.fill(1)));
        assertArrayEquals(new int[]{MAX - 1, 0}, widths(MAX, ColumnWidth.fixed(MAX), ColumnWidth.fixed(MAX)));
    }

    @Test
    void columnWidthsRejectsInvalidArguments() {
        assertEquals("widths", assertThrows(NullPointerException.class,
                () -> Table.columnWidths(null, -1)).getMessage());
        assertEquals("available must not be negative: -1", assertThrows(IllegalArgumentException.class,
                () -> Table.columnWidths(List.of(), -1)).getMessage());
        assertEquals("widths must not be empty", assertThrows(IllegalArgumentException.class,
                () -> Table.columnWidths(List.of(), 5)).getMessage());
    }

    @Test
    void constructorRejectsNullAndEmptyColumns() {
        assertEquals("columns", assertThrows(NullPointerException.class, () -> new Table<String>(null)).getMessage());
        assertThrows(NullPointerException.class, () -> new Table<String>(Arrays.asList(
                new Column<>("A", ColumnWidth.fill(1), Function.identity()), null)));
        assertEquals("columns must not be empty", assertThrows(IllegalArgumentException.class,
                () -> new Table<String>(List.of())).getMessage());
    }

    @Test
    void columnAndWidthValidation() {
        Function<String, String> cell = Function.identity();
        assertEquals("header", assertThrows(NullPointerException.class,
                () -> new Column<>(null, null, null)).getMessage());
        assertEquals("width", assertThrows(NullPointerException.class,
                () -> new Column<>("A", null, null)).getMessage());
        assertEquals("cell", assertThrows(NullPointerException.class,
                () -> new Column<String>("A", ColumnWidth.fill(1), null)).getMessage());
        assertEquals("", new Column<>("", ColumnWidth.fixed(1), cell).header());

        assertEquals("columns must be positive: 0", assertThrows(IllegalArgumentException.class,
                () -> ColumnWidth.fixed(0)).getMessage());
        assertEquals("columns must be positive: -1", assertThrows(IllegalArgumentException.class,
                () -> new ColumnWidth.Fixed(-1)).getMessage());
        assertEquals("weight must be positive: 0", assertThrows(IllegalArgumentException.class,
                () -> ColumnWidth.fill(0)).getMessage());
        assertEquals("weight must be positive: -5", assertThrows(IllegalArgumentException.class,
                () -> new ColumnWidth.Fill(-5)).getMessage());
        assertEquals(new ColumnWidth.Fixed(7), ColumnWidth.fixed(7));
        assertEquals(new ColumnWidth.Fill(3), ColumnWidth.fill(3));
    }

    @Test
    void columnsAndRowsAreUnmodifiable() {
        List<Column<Entry>> source = new ArrayList<>(table().columns());
        Table<Entry> table = new Table<>(source);
        source.clear();
        assertEquals(3, table.columns().size());
        assertThrows(UnsupportedOperationException.class, () -> table.columns().clear());

        List<Entry> rows = new ArrayList<>(List.of(new Entry("1", "a", "b")));
        table.setRows(rows);
        rows.clear();
        assertEquals(1, table.rows().size());
        assertThrows(UnsupportedOperationException.class, () -> table.rows().clear());
    }

    @Test
    void newTableIsEmptyAndSetRowsSelectsFirst() {
        Table<Entry> table = table();
        assertEquals(List.of(), table.rows());
        assertEquals(OptionalInt.empty(), table.selectedIndex());
        assertEquals(Optional.empty(), table.selectedRow());
        assertEquals(0, table.scrollOffset());
        assertFalse(table.isFocused());

        Entry first = new Entry("1", "a", "b");
        table.setRows(List.of(first, new Entry("2", "c", "d")));
        assertEquals(OptionalInt.of(0), table.selectedIndex());
        assertEquals(Optional.of(first), table.selectedRow());

        assertEquals("rows", assertThrows(NullPointerException.class, () -> table.setRows(null)).getMessage());
        assertThrows(NullPointerException.class, () -> table.setRows(Arrays.asList(first, null)));
        assertEquals(2, table.rows().size());
        assertEquals("index out of range [0, 2): 2",
                assertThrows(IllegalArgumentException.class, () -> table.select(2)).getMessage());
        assertEquals("index out of range [0, 0): 0",
                assertThrows(IllegalArgumentException.class, () -> table().select(0)).getMessage());

        assertSame(Cmd.none(), table.onFocusGained());
        assertTrue(table.isFocused());
        assertSame(Cmd.none(), table.onFocusLost());
        assertFalse(table.isFocused());
    }

    @Test
    void headerDrawnBoldInEveryColumn() {
        Table<Entry> table = table(0);
        ScreenBuffer screen = new ScreenBuffer(12, 3);

        table.render(screen, new Region(0, 0, 12, 3), THEME);

        assertEquals("ID  Name  St", row(screen, 0));
        assertRowStyle(screen, 0, 0, 12, HEADER);
        assertEquals("            ", row(screen, 1));
        assertRowStyle(screen, 1, 0, 12, BASE);
        assertRowStyle(screen, 2, 0, 12, BASE);
    }

    @Test
    void cellsDrawnAtColumnOffsetsWithGaps() {
        Table<Entry> table = table();
        table.setRows(List.of(new Entry("1", "alpha", "ok"), new Entry("22", "beta", "no")));
        table.select(1);
        ScreenBuffer screen = marked(14, 4);

        table.render(screen, new Region(1, 0, 12, 4), THEME);

        assertEquals("xID  Name  Stx", row(screen, 0));
        assertEquals("x1   alpha okx", row(screen, 1));
        assertEquals("x22  beta  nox", row(screen, 2));
        assertEquals("x            x", row(screen, 3));
        assertRowStyle(screen, 1, 1, 13, BASE);
        assertEquals(MARK, screen.get(0, 1).style());
        assertEquals(MARK, screen.get(13, 1).style());
    }

    @Test
    void selectedRowHighlightSpansGaps() {
        Table<Entry> table = table(3);
        table.select(1);
        ScreenBuffer screen = new ScreenBuffer(12, 4);

        table.render(screen, new Region(0, 0, 12, 4), THEME);
        assertRowStyle(screen, 1, 0, 12, BASE);
        assertRowStyle(screen, 2, 0, 12, UNFOCUSED);
        assertRowStyle(screen, 3, 0, 12, BASE);

        table.onFocusGained();
        table.render(screen, new Region(0, 0, 12, 4), THEME);
        assertEquals("1   row1  ok", row(screen, 2));
        assertRowStyle(screen, 2, 0, 12, FOCUSED);
        assertRowStyle(screen, 0, 0, 12, HEADER);
    }

    @Test
    void columnsPastRegionEdgeAreClipped() {
        List<Integer> called = new ArrayList<>();
        Table<String> table = new Table<>(List.of(
                new Column<>("AAAAAAA", ColumnWidth.fixed(5), value -> {
                    called.add(0);
                    return "aaaaaaa";
                }),
                new Column<>("BBBBBBB", ColumnWidth.fixed(5), value -> {
                    called.add(1);
                    return "bbbbbbb";
                }),
                new Column<>("CCCCCCC", ColumnWidth.fixed(5), value -> {
                    called.add(2);
                    return "ccccccc";
                })));
        table.setRows(List.of("r"));
        ScreenBuffer screen = marked(12, 2);

        table.render(screen, new Region(1, 0, 8, 2), THEME);

        assertEquals("xAAAAA B xxx", row(screen, 0));
        assertEquals("xaaaaa b xxx", row(screen, 1));
        assertEquals(List.of(0, 1), called);
        assertEquals(MARK, screen.get(9, 1).style());
    }

    @Test
    void wideHeaderCutAtColumnBoundary() {
        Table<String> table = new Table<>(List.of(
                new Column<>("ab" + HAN, ColumnWidth.fixed(3), Function.identity()),
                new Column<>("zz", ColumnWidth.fixed(2), Function.identity())));
        ScreenBuffer screen = new ScreenBuffer(8, 1);

        table.render(screen, new Region(0, 0, 6, 1), THEME);

        assertEquals("ab  zz  ", row(screen, 0));
        assertEquals(" ", screen.get(2, 0).symbol());
        assertEquals(HEADER, screen.get(2, 0).style());
        assertEquals(" ", screen.get(3, 0).symbol());
        assertEquals(HEADER, screen.get(3, 0).style());
        assertFalse(screen.get(3, 0).isContinuation());
        assertEquals(Style.DEFAULT, screen.get(6, 0).style());
    }

    // Guards the observable contract only: a cell outside the region never takes a widget style, on the
    // header row and on the selected row. It cannot tell a fill highlight from a restyle one.
    @Test
    void wideCharactersCutAtBothRegionEdgesKeepTheirOwnStyle() {
        Table<String> table = single();
        table.setRows(List.of("abc"));
        table.onFocusGained();
        ScreenBuffer screen = new ScreenBuffer(8, 2);
        for (int y = 0; y < 2; y++) {
            screen.putString(1, y, HAN, MARK);
            screen.putString(5, y, HAN, MARK);
        }

        table.render(screen, new Region(2, 0, 4, 2), THEME);

        for (int y = 0; y < 2; y++) {
            assertEquals(" ", screen.get(1, y).symbol());
            assertEquals(MARK, screen.get(1, y).style());
            assertEquals(" ", screen.get(6, y).symbol());
            assertFalse(screen.get(6, y).isContinuation());
            assertEquals(MARK, screen.get(6, y).style());
            assertEquals(Style.DEFAULT, screen.get(0, y).style());
            assertEquals(Style.DEFAULT, screen.get(7, y).style());
        }
        assertRowStyle(screen, 1, 2, 6, FOCUSED);
    }

    @Test
    void cellReturningNullThrows() {
        Table<String> table = new Table<>(List.of(
                new Column<>("A", ColumnWidth.fixed(2), Function.identity()),
                new Column<>("B", ColumnWidth.fixed(2), value -> null)));
        table.setRows(List.of("x"));
        ScreenBuffer screen = new ScreenBuffer(5, 2);

        NullPointerException e = assertThrows(NullPointerException.class,
                () -> table.render(screen, new Region(0, 0, 5, 2), THEME));

        assertEquals("cell returned null", e.getMessage());
        assertEquals("x    ", row(screen, 1));
    }

    @Test
    void cellCalledOnlyForVisibleRowsAndColumns() {
        List<String> called = new ArrayList<>();
        Table<Integer> table = new Table<>(List.of(
                new Column<>("A", ColumnWidth.fixed(4), value -> {
                    called.add("A" + value);
                    return "a";
                }),
                new Column<>("B", ColumnWidth.fixed(4), value -> {
                    called.add("B" + value);
                    return "b";
                })));
        List<Integer> rows = new ArrayList<>();
        for (int index = 0; index < 100; index++) {
            rows.add(index);
        }
        table.setRows(rows);
        table.select(50);

        table.render(new ScreenBuffer(10, 10), new Region(0, 0, 4, 4), THEME);
        assertEquals(List.of("A48", "A49", "A50"), called);

        called.clear();
        table.select(0);
        table.render(new ScreenBuffer(10, 8), new Region(0, 5, 10, 10), THEME);
        assertEquals(List.of("A0", "B0", "A1", "B1"), called);
    }

    @Test
    void headerOnlyRegion() {
        Table<Entry> table = table(10);
        ScreenBuffer screen = new ScreenBuffer(12, 5);

        table.render(screen, new Region(0, 0, 12, 1), THEME);
        assertEquals("ID  Name  St", row(screen, 0));
        assertEquals(0, table.scrollOffset());

        table.handleKey(key(SpecialKeyType.PAGE_DOWN));
        assertEquals(OptionalInt.of(1), table.selectedIndex());
        table.handleKey(key(SpecialKeyType.END));
        assertEquals(OptionalInt.of(9), table.selectedIndex());
        table.render(screen, new Region(0, 0, 12, 1), THEME);
        assertEquals(0, table.scrollOffset());

        table.render(screen, new Region(0, 0, 12, 4), THEME);
        assertEquals(7, table.scrollOffset());
        assertEquals("9   row9  ok", row(screen, 3));
    }

    @Test
    void stickyScrollingUsesBodyHeight() {
        Table<Entry> table = table(10);
        ScreenBuffer screen = new ScreenBuffer(12, 4);
        Region region = new Region(0, 0, 12, 4);
        table.select(5);

        table.render(screen, region, THEME);
        assertEquals(3, table.scrollOffset());
        assertEquals("ID  Name  St", row(screen, 0));
        assertEquals("3   row3  ok", row(screen, 1));
        assertEquals("5   row5  ok", row(screen, 3));

        table.handleKey(key(SpecialKeyType.UP));
        table.handleKey(key(SpecialKeyType.UP));
        table.render(screen, region, THEME);
        assertEquals(3, table.scrollOffset());

        table.handleKey(key(SpecialKeyType.UP));
        table.render(screen, region, THEME);
        assertEquals(2, table.scrollOffset());

        table.setRows(List.of(new Entry("a", "b", "c")));
        table.render(screen, region, THEME);
        assertEquals(0, table.scrollOffset());
        assertEquals("a   b     c ", row(screen, 1));
    }

    @Test
    void renderRejectsNullsAndEmptyRegionDrawsNothing() {
        Table<Entry> table = table(3);
        ScreenBuffer screen = marked(6, 6);
        Region region = new Region(0, 0, 6, 6);
        assertEquals("screen", assertThrows(NullPointerException.class,
                () -> table.render(null, null, null)).getMessage());
        assertEquals("region", assertThrows(NullPointerException.class,
                () -> table.render(screen, null, null)).getMessage());
        assertEquals("theme", assertThrows(NullPointerException.class,
                () -> table.render(screen, region, null)).getMessage());

        Frame before = screen.toFrame();
        table.render(screen, new Region(1, 1, 0, 3), THEME);
        table.render(screen, new Region(1, 1, 3, 0), THEME);
        assertEquals(before, screen.toFrame());
        assertSame(DispatchResult.ignored(), table.handleMouse(press(1, 1)));
    }

    @Test
    void renderTwiceGivesEqualFrames() {
        Table<Entry> table = table(10);
        table.select(8);
        table.onFocusGained();
        ScreenBuffer first = new ScreenBuffer(12, 5);
        ScreenBuffer second = new ScreenBuffer(12, 5);

        table.render(first, new Region(0, 0, 12, 5), THEME);
        int offset = table.scrollOffset();
        table.render(second, new Region(0, 0, 12, 5), THEME);

        assertEquals(first.toFrame(), second.toFrame());
        assertEquals(offset, table.scrollOffset());
    }

    @Test
    void renderLeavesCursorUntouched() {
        Table<Entry> table = table(3);
        table.onFocusGained();
        ScreenBuffer screen = new ScreenBuffer(12, 5);
        screen.setCursor(new Position(11, 4));

        table.render(screen, new Region(0, 0, 12, 5), THEME);
        assertEquals(Optional.of(new Position(11, 4)), screen.cursor());

        ScreenBuffer hidden = new ScreenBuffer(12, 5);
        table.render(hidden, new Region(0, 0, 12, 5), THEME);
        assertEquals(Optional.empty(), hidden.cursor());
    }

    @Test
    void keysNavigateAndEnterSubmits() {
        List<String> events = new ArrayList<>();
        Table<Entry> table = table(3);
        table.onSelectionChange(entry -> {
            events.add("select " + entry.name());
            return Cmd.none();
        });
        table.onSubmit(entry -> {
            events.add("submit " + entry.name());
            return Cmd.quit();
        });

        assertTrue(table.handleKey(key(SpecialKeyType.DOWN)).isConsumed());
        assertTrue(table.handleKey(key(SpecialKeyType.END)).isConsumed());
        assertSame(DispatchResult.consumed(), table.handleKey(key(SpecialKeyType.DOWN)));
        assertTrue(table.handleKey(key(SpecialKeyType.HOME)).isConsumed());
        assertSame(Cmd.quit(), consumedCommand(table.handleKey(key(SpecialKeyType.ENTER))));
        assertEquals(List.of("select row1", "select row2", "select row0", "submit row0"), events);

        assertSame(DispatchResult.ignored(), table.handleKey(key(SpecialKeyType.TAB)));
        assertSame(DispatchResult.ignored(),
                table.handleKey(new KeyEvent.SpecialKey(SpecialKeyType.DOWN, Modifiers.SHIFT)));
        assertSame(DispatchResult.ignored(), table.handleKey(new KeyEvent.CharKey('j', Modifiers.NONE)));
        assertSame(DispatchResult.ignored(), table.handleKey(new KeyEvent.FunctionKey(5, Modifiers.NONE)));
        assertSame(DispatchResult.ignored(), table.handleKey(key(SpecialKeyType.LEFT)));
        assertEquals("key", assertThrows(NullPointerException.class, () -> table.handleKey(null)).getMessage());

        Table<Entry> empty = table();
        empty.onSubmit(entry -> Cmd.quit());
        assertSame(DispatchResult.consumed(), empty.handleKey(key(SpecialKeyType.PAGE_DOWN)));
        assertSame(DispatchResult.ignored(), empty.handleKey(key(SpecialKeyType.ENTER)));
        assertSame(DispatchResult.ignored(), table(2).handleKey(key(SpecialKeyType.ENTER)));
    }

    @Test
    void pageSizeIsBodyHeight() {
        Table<Entry> table = table(20);
        table.handleKey(key(SpecialKeyType.PAGE_DOWN));
        assertEquals(OptionalInt.of(1), table.selectedIndex());

        table.render(new ScreenBuffer(12, 10), new Region(0, 0, 12, 5), THEME);
        table.handleKey(key(SpecialKeyType.PAGE_DOWN));
        assertEquals(OptionalInt.of(5), table.selectedIndex());
        table.handleKey(key(SpecialKeyType.PAGE_UP));
        assertEquals(OptionalInt.of(1), table.selectedIndex());
    }

    @Test
    void clickHeaderIsConsumedWithoutChange() {
        AtomicInteger calls = new AtomicInteger();
        Table<Entry> table = table(5);
        table.onSelectionChange(entry -> {
            calls.incrementAndGet();
            return Cmd.none();
        });
        table.render(new ScreenBuffer(20, 10), new Region(2, 1, 12, 4), THEME);

        assertSame(DispatchResult.consumed(), table.handleMouse(press(5, 1)));
        assertEquals(OptionalInt.of(0), table.selectedIndex());
        assertSame(DispatchResult.ignored(),
                table.handleMouse(mouse(MouseEvent.Action.PRESS, MouseEvent.Button.RIGHT, 5, 1)));
        assertSame(DispatchResult.ignored(), table.handleMouse(wheel(MouseEvent.Action.MOVE, 5, 1)));
        assertEquals(0, calls.get());

        assertTrue(table.handleMouse(wheel(MouseEvent.Action.SCROLL_DOWN, 5, 1)).isConsumed());
        assertEquals(OptionalInt.of(1), table.selectedIndex());
        assertEquals(1, calls.get());
    }

    @Test
    void clickBodyRowSelectsWithScroll() {
        List<String> changes = new ArrayList<>();
        Table<Entry> table = table(10);
        table.select(6);
        table.render(new ScreenBuffer(20, 10), new Region(2, 1, 12, 4), THEME);
        assertEquals(4, table.scrollOffset());
        table.onSelectionChange(entry -> {
            changes.add(entry.name());
            return Cmd.quit();
        });

        assertSame(Cmd.quit(), consumedCommand(table.handleMouse(press(3, 2))));
        assertEquals(OptionalInt.of(4), table.selectedIndex());
        assertSame(DispatchResult.consumed(), table.handleMouse(press(13, 2)));
        table.handleMouse(press(13, 4));
        assertEquals(OptionalInt.of(6), table.selectedIndex());
        assertEquals(List.of("row4", "row6"), changes);

        assertSame(DispatchResult.ignored(), table.handleMouse(press(14, 2)));
        assertSame(DispatchResult.ignored(), table.handleMouse(press(3, 5)));
        assertSame(DispatchResult.ignored(),
                table.handleMouse(mouse(MouseEvent.Action.RELEASE, MouseEvent.Button.LEFT, 3, 2)));
        assertSame(DispatchResult.ignored(),
                table.handleMouse(mouse(MouseEvent.Action.DRAG, MouseEvent.Button.LEFT, 3, 2)));

        Table<Entry> shortTable = table(1);
        shortTable.render(new ScreenBuffer(20, 10), new Region(0, 0, 12, 4), THEME);
        assertSame(DispatchResult.consumed(), shortTable.handleMouse(press(0, 3)));
        assertEquals(OptionalInt.of(0), shortTable.selectedIndex());
    }

    @Test
    void wheelMovesSelection() {
        Table<Entry> table = table(3);
        table.render(new ScreenBuffer(12, 4), new Region(0, 0, 12, 4), THEME);

        table.handleMouse(wheel(MouseEvent.Action.SCROLL_DOWN, 0, 2));
        table.handleMouse(wheel(MouseEvent.Action.SCROLL_DOWN, 0, 2));
        assertSame(DispatchResult.consumed(), table.handleMouse(wheel(MouseEvent.Action.SCROLL_DOWN, 0, 2)));
        assertEquals(OptionalInt.of(2), table.selectedIndex());
        table.handleMouse(wheel(MouseEvent.Action.SCROLL_UP, 0, 3));
        assertEquals(OptionalInt.of(1), table.selectedIndex());
        assertSame(DispatchResult.ignored(), table.handleMouse(wheel(MouseEvent.Action.SCROLL_LEFT, 0, 2)));
        assertSame(DispatchResult.ignored(), table.handleMouse(wheel(MouseEvent.Action.SCROLL_RIGHT, 0, 2)));
        assertSame(DispatchResult.ignored(), table.handleMouse(wheel(MouseEvent.Action.SCROLL_UP, 12, 2)));

        Table<Entry> empty = table();
        empty.render(new ScreenBuffer(12, 4), new Region(0, 0, 12, 4), THEME);
        assertSame(DispatchResult.consumed(), empty.handleMouse(wheel(MouseEvent.Action.SCROLL_DOWN, 0, 2)));
        assertEquals("event", assertThrows(NullPointerException.class, () -> empty.handleMouse(null)).getMessage());
    }

    @Test
    void setRowsClampsSelectionAndResetsMouseLayout() {
        Table<String> table = single();
        table.setRows(List.of("a", "b", "c", "d", "e"));
        assertSame(DispatchResult.ignored(), table.handleMouse(press(0, 1)));
        ScreenBuffer screen = new ScreenBuffer(5, 8);
        table.render(screen, new Region(0, 0, 5, 8), THEME);
        table.select(4);

        table.setRows(List.of("x", "y"));
        assertEquals(OptionalInt.of(1), table.selectedIndex());
        assertSame(DispatchResult.ignored(), table.handleMouse(press(0, 1)));

        table.render(screen, new Region(0, 0, 5, 8), THEME);
        assertTrue(table.handleMouse(press(0, 1)).isConsumed());
        assertEquals(OptionalInt.of(0), table.selectedIndex());

        table.setRows(List.of());
        assertEquals(OptionalInt.empty(), table.selectedIndex());
        table.setRows(List.of("p"));
        assertEquals(OptionalInt.of(0), table.selectedIndex());
    }

    @Test
    void listenerContracts() {
        AtomicInteger calls = new AtomicInteger();
        Table<String> table = single();
        table.setRows(List.of("a", "b", "c"));
        assertSame(table, table.onSelectionChange(value -> {
            calls.incrementAndGet();
            return Cmd.quit();
        }));
        assertEquals("listener",
                assertThrows(NullPointerException.class, () -> table.onSelectionChange(null)).getMessage());
        assertEquals("listener", assertThrows(NullPointerException.class, () -> table.onSubmit(null)).getMessage());

        table.select(2);
        table.setRows(List.of("a", "b"));
        assertEquals(0, calls.get());
        table.handleKey(key(SpecialKeyType.UP));
        assertEquals(1, calls.get());

        table.onSelectionChange(value -> null);
        assertEquals("onSelectionChange listener returned null", assertThrows(NullPointerException.class,
                () -> table.handleKey(key(SpecialKeyType.DOWN))).getMessage());
        assertEquals(OptionalInt.of(1), table.selectedIndex());

        IllegalStateException failure = new IllegalStateException("boom");
        table.onSelectionChange(value -> {
            throw failure;
        });
        assertSame(failure, assertThrows(IllegalStateException.class, () -> table.handleKey(key(SpecialKeyType.HOME))));
        assertEquals(OptionalInt.of(0), table.selectedIndex());

        assertSame(table, table.onSubmit(value -> null));
        assertEquals("onSubmit listener returned null", assertThrows(NullPointerException.class,
                () -> table.handleKey(key(SpecialKeyType.ENTER))).getMessage());

        table.onSelectionChange(value -> {
            table.setRows(List.of());
            return Cmd.quit();
        });
        assertSame(Cmd.quit(), consumedCommand(table.handleKey(key(SpecialKeyType.END))));
        assertEquals(OptionalInt.empty(), table.selectedIndex());
    }
}
