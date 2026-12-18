package de.splatgames.aether.tui.widgets;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Focusable;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.widgets.internal.ClippedText;
import de.splatgames.aether.tui.widgets.internal.RowNavigation;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;
import org.jetbrains.annotations.VisibleForTesting;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Function;

/**
 * A table of rows under a header line, with columns of fixed or proportional width, a single row
 * selection by keyboard and mouse, a scrolling window that follows the selection, and listeners for
 * selection changes and Enter.
 *
 * <p>A {@code Table} is a mutable component. Its columns are fixed when it is created; its rows are
 * replaced with {@link #setRows(List)}. It becomes a member of its view's {@link FocusRing}, which
 * hands it keys while it has the focus; the view passes mouse events to
 * {@link #handleMouse(MouseEvent)} itself and calls {@link #render(ScreenBuffer, Region, Theme)} every
 * frame with the region the table occupies. The first row of the region shows the column headers,
 * the rows below show one row each. What the user does is reported outward through
 * {@link #onSelectionChange(Function)} and {@link #onSubmit(Function)}, whose returned {@link Cmd}
 * becomes the result of the key or mouse event that caused it.</p>
 *
 * <h2>Columns</h2>
 * <p>A {@link Column} has a header, a {@link ColumnWidth} and a cell function that turns a row into
 * the text of its cell. Adjacent columns are separated by one blank column. The width of the region
 * is shared out on every render:</p>
 * <ol>
 *   <li>the gaps are taken first: {@code n} columns need {@code n - 1} of them;</li>
 *   <li>each {@link ColumnWidth.Fixed} column, in declaration order, gets its width, or what is
 *       left if less - a later fixed column can therefore get less than its width, or nothing;</li>
 *   <li>the rest is shared among the {@link ColumnWidth.Fill} columns in proportion to their
 *       weights, rounded down, and the columns lost to rounding go one each to the first fill
 *       columns in declaration order.</li>
 * </ol>
 * <p>Worked example: the columns {@code fixed(6)}, {@code fill(1)}, {@code fill(2)} in a region 40
 * columns wide. Two gaps leave 38 columns; the fixed column takes 6, leaving 32; the weights share
 * them as {@code 32 * 1 / 3 = 10} and {@code 32 * 2 / 3 = 21}, and the one column lost to rounding
 * goes to the first fill column. The widths are {@code [6, 11, 21]}, and the columns start at
 * {@code 0}, {@code 7} and {@code 19}. A column of width {@code 0} is not drawn. A cell or header
 * wider than its column is cut at the column's width without splitting a wide character; it is
 * never drawn into the gap or the next column.</p>
 *
 * <h2>Selection</h2>
 * <p>A table without rows has no selection; a table with rows always has exactly one selected row.
 * {@link #setRows(List)} keeps the selected <em>index</em>, clamped to the new rows, and selects the
 * first row when the table was empty before. {@link #select(int)} selects an index from code.</p>
 *
 * <h2>Keys</h2>
 * <table class="striped">
 *   <caption>Keys a table handles, all without modifiers; every other key is ignored</caption>
 *   <thead>
 *     <tr><th scope="col">Key</th><th scope="col">Action</th></tr>
 *   </thead>
 *   <tbody>
 *     <tr><td>Up, Down</td><td>select the previous or next row, stopping at the ends</td></tr>
 *     <tr><td>Home, End</td><td>select the first or last row</td></tr>
 *     <tr><td>Page Up, Page Down</td><td>move the selection by the number of body rows the last
 *         render showed, at least one, stopping at the ends</td></tr>
 *     <tr><td>Enter</td><td>call the submit listener with the selected row; ignored if there is no
 *         submit listener or no row</td></tr>
 *   </tbody>
 * </table>
 * <p>A navigation key is consumed even when it changes nothing, also in an empty table. The
 * selection never wraps around. Characters, function keys, Tab and Shift+Tab, Left, Right and the
 * listed keys with any modifier, Shift included, are ignored.</p>
 *
 * <h2>Mouse</h2>
 * <table class="striped">
 *   <caption>Mouse events a table handles inside the region of its last render</caption>
 *   <thead>
 *     <tr><th scope="col">Event</th><th scope="col">Action</th></tr>
 *   </thead>
 *   <tbody>
 *     <tr><td>left button press on a row</td><td>select that row</td></tr>
 *     <tr><td>left button press on the header or below the last row</td><td>consumed, nothing
 *         changes</td></tr>
 *     <tr><td>wheel up, wheel down, over the header or the rows</td><td>like Up and Down</td></tr>
 *   </tbody>
 * </table>
 * <p>Other buttons, releases, drags, motion and horizontal wheel steps are ignored, and so is every
 * event outside the region. Before the first render, and after {@link #setRows(List)} until the next
 * render, every mouse event is ignored. The view's {@code mouseMode()} must be {@code BUTTONS} or
 * {@code ALL_MOTION} for clicks to arrive. A click does not move the focus.</p>
 *
 * <h2>Scrolling</h2>
 * <p>When there are more rows than body lines, the table shows a sticky window of rows that follows
 * the selection, exactly like {@link ListWidget}: it moves only when the selection would leave it,
 * and moves up when rows are removed or the region grows. The header stays in place.
 * {@link #scrollOffset()} reports the first row the last render showed.</p>
 *
 * <h2>Styles</h2>
 * <ul>
 *   <li>the region, the gaps and every unselected row - {@code theme.baseStyle()};</li>
 *   <li>the header line, across the whole width - the base style with bold;</li>
 *   <li>the selected row while focused - the base style with the accent foreground and reverse
 *       video; while not focused - the accent foreground and bold.</li>
 * </ul>
 * <p>The selected row's style covers the whole width of the region, gaps included, so the highlight
 * is one continuous bar.</p>
 *
 * <h2>Listeners</h2>
 * <p>{@link #onSelectionChange(Function)} is called with the newly selected row when a key, click or
 * wheel step moves the selection to another row; {@link #onSubmit(Function)} with the selected row
 * for Enter. A listener is called synchronously from inside {@link #handleKey(KeyEvent)} or
 * {@link #handleMouse(MouseEvent)}, after the selection has changed, and its command becomes the
 * {@link DispatchResult.Consumed} the handler returns. Nothing of the table is read or written after
 * the listener returns, so it may call {@link #setRows(List)} or {@link #select(int)}. A listener
 * returning {@code null} makes the handler throw {@link NullPointerException} with the message
 * {@code "onSelectionChange listener returned null"} or {@code "onSubmit listener returned null"}; an
 * exception thrown by a listener propagates; in both cases the selection stays moved.
 * {@link #setRows(List)} and {@link #select(int)} never call a listener. Registering a listener
 * replaces the previous one.</p>
 *
 * <h2>Using It From a View</h2>
 * <pre>{@code
 * record Proc(int pid, String name, double cpu) { }
 *
 * final class ProcessView implements View {
 *     private final Table<Proc> table = new Table<>(List.of(
 *             new Table.Column<>("PID", Table.ColumnWidth.fixed(7), proc -> Integer.toString(proc.pid())),
 *             new Table.Column<>("Command", Table.ColumnWidth.fill(1), Proc::name),
 *             new Table.Column<>("CPU %", Table.ColumnWidth.fixed(6), proc -> "%.1f".formatted(proc.cpu()))));
 *     private final FocusRing focus = new FocusRing();
 *
 *     ProcessView(List<Proc> processes) {
 *         table.setRows(processes);
 *         table.onSubmit(proc -> Cmd.run(() -> kill(proc.pid()), Killed::new, KillFailed::new));
 *     }
 *
 *     @Override
 *     public MouseMode mouseMode() {
 *         return MouseMode.BUTTONS;
 *     }
 *
 *     @Override
 *     public Cmd onEnter(ViewContext context) {
 *         return focus.contains(table) ? Cmd.none() : focus.add(table);
 *     }
 *
 *     @Override
 *     public DispatchResult handle(Msg msg) {
 *         return switch (msg) {
 *             case Msg.Input(MouseEvent mouse) -> table.handleMouse(mouse);
 *             case Msg.Input(InputEvent event) -> focus.dispatch(event);
 *             default -> DispatchResult.ignored();
 *         };
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         table.render(screen, new Region(0, 0, screen.width(), screen.height()),
 *                 AetherContext.current().theme());
 *     }
 * }
 * }</pre>
 *
 * <h2>Performance Notes</h2>
 * <p>{@link #setRows(List)} copies the list, linear in its size. Key and mouse handling are constant
 * time apart from the listener. {@link #render(ScreenBuffer, Region, Theme)} computes the column
 * widths, linear in the number of columns, and calls the cell functions only for the rows it draws
 * and the columns with a width, so its cost is independent of the number of rows.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. A table is confined to the thread that runs its view - in an application the
 * event loop thread. No thread check is made. Other threads post a message to the event loop instead
 * of calling it.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * record Dependency(String artifact, String version) { }
 *
 * Table<Dependency> dependencies = new Table<>(List.of(
 *         new Table.Column<>("Artifact", Table.ColumnWidth.fill(3), Dependency::artifact),
 *         new Table.Column<>("Version", Table.ColumnWidth.fill(1), Dependency::version)));
 * dependencies.setRows(List.of(new Dependency("junit-jupiter", "5.11.0"), new Dependency("annotations", "26.1.0")));
 * dependencies.onSelectionChange(dependency -> Cmd.run(() -> repository.latest(dependency), Latest::new, Failed::new));
 *
 * ScreenBuffer screen = new ScreenBuffer(40, 10);
 * dependencies.render(screen, new Region(0, 0, 40, 10), Theme.dark());
 * // row 0: the bold header, rows 1 and 2: the dependencies
 * dependencies.handleKey(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.DOWN, Modifiers.NONE));
 * // the selection moved to "annotations"; the result carries the listener's Cmd.run
 * }</pre>
 *
 * @param <R> the type of the rows
 * @author Erik Pförtner
 * @see Column
 * @see ColumnWidth
 * @see ListWidget
 * @see FocusRing
 * @since 0.1.0
 */
public final class Table<R> implements Focusable {

    /**
     * The columns in display order, an unmodifiable copy made by the constructor.
     */
    @NotNull
    @Unmodifiable
    private final List<Column<R>> columns;

    /**
     * The width specification of every column, in the order of {@link #columns}.
     *
     * <p>Derived once so that rendering does not build the list again every frame.</p>
     */
    @NotNull
    @Unmodifiable
    private final List<ColumnWidth> widthSpecs;

    /**
     * The rows, an unmodifiable copy made by {@link #setRows(List)}.
     *
     * <p>Replaced as a whole. Confined to the event loop thread.</p>
     */
    @NotNull
    @Unmodifiable
    private List<R> rows = List.of();

    /**
     * The index of the selected row, or {@code -1} exactly while {@link #rows} is empty.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @Range(from = -1, to = Integer.MAX_VALUE)
    private int selected = -1;

    /**
     * The index of the first row the last render showed.
     *
     * <p>Presentation state: kept between frames so the window is sticky, corrected by
     * {@link #render(ScreenBuffer, Region, Theme)}, and used to map a click to a row. Confined to the
     * event loop thread.</p>
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    private int top;

    /**
     * Whether this table has the focus of its ring.
     *
     * <p>Confined to the event loop thread.</p>
     */
    private boolean focused;

    /**
     * The region of the last render, header included, used to hit-test mouse events.
     *
     * <p>Empty before the first render and after {@link #setRows(List)}. Confined to the event loop
     * thread.</p>
     */
    @NotNull
    private Region layout = new Region(0, 0, 0, 0);

    /**
     * The number of body rows of the last render, the step of Page Up and Page Down.
     *
     * <p>{@code 0} before the first render and for a region of one row; the key handler uses at least
     * one. Confined to the event loop thread.</p>
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    private int pageRows;

    /**
     * The listener for selection changes; {@code null} while none is registered.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @Nullable
    private Function<? super R, ? extends Cmd> selectionListener;

    /**
     * The listener for Enter; {@code null} while none is registered, in which case Enter is ignored.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @Nullable
    private Function<? super R, ? extends Cmd> submitListener;

    /**
     * Creates an empty, unfocused table with the given columns.
     *
     * <p>The table has no rows, no selection and no listener. The columns cannot be changed
     * afterwards; the list is copied.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Table<Path> files = new Table<>(List.of(
     *         new Table.Column<>("Name", Table.ColumnWidth.fill(1), path -> path.getFileName().toString()),
     *         new Table.Column<>("Size", Table.ColumnWidth.fixed(10), path -> Long.toString(size(path)))));
     * }</pre>
     *
     * @param columns the columns in display order; must not be {@code null}, must not be empty and must
     *                not contain {@code null}
     * @throws NullPointerException     if {@code columns} is {@code null} (message {@code "columns"}) or
     *                                  contains {@code null}
     * @throws IllegalArgumentException if {@code columns} is empty; the message is
     *                                  {@code "columns must not be empty"}
     */
    public Table(@NotNull final List<Column<R>> columns) {
        Objects.requireNonNull(columns, "columns");
        final List<Column<R>> copy = List.copyOf(columns);
        if (copy.isEmpty()) {
            throw new IllegalArgumentException("columns must not be empty");
        }
        this.columns = copy;
        this.widthSpecs = copy.stream().map(Column::width).toList();
    }

    /**
     * Returns the columns.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * List<String> headers = table.columns().stream().map(Table.Column::header).toList();
     * }</pre>
     *
     * @return the unmodifiable columns in display order; never empty, never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<Column<R>> columns() {
        return this.columns;
    }

    /**
     * Returns the rows.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * int count = table.rows().size();
     * }</pre>
     *
     * @return the unmodifiable rows in display order; empty if none are set; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<R> rows() {
        return this.rows;
    }

    /**
     * Replaces the rows.
     *
     * <p>The list is copied. The selection becomes: none for no rows; the first row if there was no
     * selection before; otherwise the previous index, clamped to the last row. No listener is
     * called.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // refreshed process list arrived as a message
     * case ProcessesLoaded(List<Proc> processes) -> {
     *     table.setRows(processes);
     *     yield DispatchResult.consumed();
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Mouse events are ignored until the next render. The visible window is corrected by the next
     * render.</p>
     *
     * @param rows the new rows in display order; must not be {@code null} and must not contain
     *             {@code null}; may be empty
     * @throws NullPointerException if {@code rows} is {@code null} (message {@code "rows"}) or contains
     *                              {@code null}; the table is unchanged in both cases
     */
    public void setRows(@NotNull final List<? extends R> rows) {
        Objects.requireNonNull(rows, "rows");
        final List<R> copy = List.copyOf(rows);
        this.rows = copy;
        if (copy.isEmpty()) {
            this.selected = -1;
        } else if (this.selected < 0) {
            this.selected = 0;
        } else {
            this.selected = Math.min(this.selected, copy.size() - 1);
        }
        this.layout = new Region(0, 0, 0, 0);
    }

    /**
     * Returns the index of the selected row.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * table.selectedIndex().ifPresent(index -> status = "row " + (index + 1));
     * }</pre>
     *
     * @return the selected index, in {@code [0, rows().size())}; empty exactly when there are no rows;
     *         never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public OptionalInt selectedIndex() {
        return this.selected < 0 ? OptionalInt.empty() : OptionalInt.of(this.selected);
    }

    /**
     * Returns the selected row.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Optional<Proc> target = table.selectedRow();
     * }</pre>
     *
     * @return the selected row; empty exactly when there are no rows; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<R> selectedRow() {
        return this.selected < 0 ? Optional.empty() : Optional.of(this.rows.get(this.selected));
    }

    /**
     * Selects the row at an index.
     *
     * <p>No listener is called. The visible window is moved by the next render.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * table.setRows(processes);
     * table.select(processes.size() - 1);
     * }</pre>
     *
     * @param index the index to select, {@code 0 <= index < rows().size()}
     * @throws IllegalArgumentException if {@code index} is out of range - always for an empty table; the
     *                                  message is {@code "index out of range [0, <size>): <index>"}
     */
    public void select(@Range(from = 0, to = Integer.MAX_VALUE) final int index) {
        final int size = this.rows.size();
        if (index < 0 || index >= size) {
            throw new IllegalArgumentException("index out of range [0, " + size + "): " + index);
        }
        this.selected = index;
    }

    /**
     * Returns the index of the first row the last render showed below the header.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * boolean moreAbove = table.scrollOffset() > 0;
     * }</pre>
     *
     * @return the first visible row index; {@code 0} before the first render
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int scrollOffset() {
        return this.top;
    }

    /**
     * Returns whether this table has the focus.
     *
     * <p>The state follows {@link #onFocusGained()} and {@link #onFocusLost()} and decides the style
     * of the selected row.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd none = table.onFocusGained();
     * table.isFocused();   // true
     * }</pre>
     *
     * @return {@code true} between {@link #onFocusGained()} and the next {@link #onFocusLost()}
     */
    @Contract(pure = true)
    public boolean isFocused() {
        return this.focused;
    }

    /**
     * Registers the listener called when the user moves the selection to another row.
     *
     * <p>The listener receives the newly selected row and returns the command the change causes,
     * which becomes the result of the handler. It replaces any listener registered before. It is not
     * called when the selection stays where it is, nor for {@link #select(int)} or
     * {@link #setRows(List)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * table.onSelectionChange(proc -> {
     *     details = "PID " + proc.pid() + ": " + proc.name();
     *     return Cmd.none();
     * });
     * }</pre>
     *
     * @param listener receives the newly selected row and returns a command; must not be {@code null},
     *                 must not return {@code null}
     * @return this table, for chaining
     * @throws NullPointerException if {@code listener} is {@code null}; the message is
     *                              {@code "listener"}
     */
    @Contract("_ -> this")
    @NotNull
    public Table<R> onSelectionChange(@NotNull final Function<? super R, ? extends Cmd> listener) {
        this.selectionListener = Objects.requireNonNull(listener, "listener");
        return this;
    }

    /**
     * Registers the listener called when Enter is pressed on a table with rows.
     *
     * <p>The listener receives the selected row and returns the command the submission causes, which
     * becomes the result of the handler. It replaces any listener registered before. While no submit
     * listener is registered, Enter is ignored and reaches the view.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * table.onSubmit(proc -> Cmd.run(() -> kill(proc.pid()), Killed::new, KillFailed::new));
     * }</pre>
     *
     * @param listener receives the selected row and returns a command; must not be {@code null}, must
     *                 not return {@code null}
     * @return this table, for chaining
     * @throws NullPointerException if {@code listener} is {@code null}; the message is
     *                              {@code "listener"}
     */
    @Contract("_ -> this")
    @NotNull
    public Table<R> onSubmit(@NotNull final Function<? super R, ? extends Cmd> listener) {
        this.submitListener = Objects.requireNonNull(listener, "listener");
        return this;
    }

    /**
     * Moves the selection or submits it for a key, following the key table in the class
     * documentation.
     *
     * <p>The method does not depend on {@link #isFocused()}. Tab and Shift+Tab are always ignored, so a
     * {@link FocusRing} uses them for traversal.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * table.handleKey(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.PAGE_DOWN, Modifiers.NONE));   // consumed
     * table.handleKey(new KeyEvent.CharKey('k', Modifiers.NONE));                                    // ignored
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>If a listener returns {@code null} or throws, the selection is already moved.</p>
     *
     * @param key the key; must not be {@code null}
     * @return {@link DispatchResult#consumed()} for a handled key, a {@link DispatchResult.Consumed}
     *         carrying the listener's command if a listener was called, or
     *         {@link DispatchResult#ignored()}; never {@code null}
     * @throws NullPointerException if {@code key} is {@code null} (message {@code "key"}), or a
     *                              listener returns {@code null} (message
     *                              {@code "onSelectionChange listener returned null"} or
     *                              {@code "onSubmit listener returned null"})
     */
    @Override
    @NotNull
    public DispatchResult handleKey(@NotNull final KeyEvent key) {
        Objects.requireNonNull(key, "key");
        return switch (key) {
            case KeyEvent.SpecialKey(KeyEvent.SpecialKeyType type, Modifiers modifiers) ->
                    handleSpecial(type, modifiers);
            case KeyEvent.CharKey ignoredCharKey -> DispatchResult.ignored();
            case KeyEvent.FunctionKey ignoredFunctionKey -> DispatchResult.ignored();
        };
    }

    /**
     * Handles a mouse event on the region of the last render, following the mouse table in the class
     * documentation.
     *
     * <p>A {@link FocusRing} does not route mouse events, so the view calls this method itself. The
     * method does not depend on {@link #isFocused()} and does not change the focus.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (msg instanceof Msg.Input(MouseEvent mouse)) {
     *     return table.handleMouse(mouse);
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>If the selection listener returns {@code null} or throws, the selection is already moved.</p>
     *
     * @param event the mouse event; must not be {@code null}
     * @return {@link DispatchResult#ignored()} for an event outside the region of the last render or
     *         one the table does not handle; otherwise {@link DispatchResult#consumed()}, or a
     *         {@link DispatchResult.Consumed} carrying the selection listener's command if it was
     *         called; never {@code null}
     * @throws NullPointerException if {@code event} is {@code null} (message {@code "event"}), or the
     *                              selection listener returns {@code null} (message
     *                              {@code "onSelectionChange listener returned null"})
     */
    @NotNull
    public DispatchResult handleMouse(@NotNull final MouseEvent event) {
        Objects.requireNonNull(event, "event");
        final Region region = this.layout;
        if (region.isEmpty() || !region.contains(event.x(), event.y())) {
            return DispatchResult.ignored();
        }
        final boolean header = event.y() == region.y();
        return switch (event.action()) {
            case PRESS -> {
                if (event.button() != MouseEvent.Button.LEFT) {
                    yield DispatchResult.ignored();
                }
                if (header) {
                    yield DispatchResult.consumed();
                }
                // Both terms are below Integer.MAX_VALUE, but their sum need not be.
                final long row = (long) this.top + (event.y() - region.y() - 1);
                yield row < this.rows.size() ? move((int) row) : DispatchResult.consumed();
            }
            case SCROLL_UP -> navigate(KeyEvent.SpecialKeyType.UP);
            case SCROLL_DOWN -> navigate(KeyEvent.SpecialKeyType.DOWN);
            case RELEASE, DRAG, MOVE, SCROLL_LEFT, SCROLL_RIGHT -> DispatchResult.ignored();
        };
    }

    /**
     * Records that this table has received the focus.
     *
     * <p>From now on the selected row is drawn in reverse video. Calling it again changes
     * nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd none = table.onFocusGained();   // without a FocusRing, the view calls it itself
     * }</pre>
     *
     * @return {@link Cmd#none()}; never {@code null}
     */
    @Override
    @NotNull
    public Cmd onFocusGained() {
        this.focused = true;
        return Cmd.none();
    }

    /**
     * Records that this table is losing the focus.
     *
     * <p>From now on the selected row is drawn bold instead of in reverse video. Calling it again
     * changes nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd none = table.onFocusLost();
     * table.isFocused();   // false
     * }</pre>
     *
     * @return {@link Cmd#none()}; never {@code null}
     */
    @Override
    @NotNull
    public Cmd onFocusLost() {
        this.focused = false;
        return Cmd.none();
    }

    /**
     * Draws the table into a region of a screen buffer.
     *
     * <ol>
     *   <li>The region is remembered for mouse hit testing, and its height minus the header line as
     *       the page size, also when it is empty.</li>
     *   <li>An empty region draws nothing and leaves the visible window unchanged.</li>
     *   <li>Every cell of the region is filled with a space in {@code theme.baseStyle()}.</li>
     *   <li>The column widths are computed from the width of the region (see "Columns" in the class
     *       documentation).</li>
     *   <li>The first row is filled in the header style, and each column with a width shows its
     *       header there.</li>
     *   <li>The visible window is moved, if needed, so that the selection lies inside the body rows.</li>
     *   <li>Each visible row is drawn on its line: the selected row is first filled across the whole
     *       width in the selection style, then every column with a width shows the text of its cell
     *       function in the row's style.</li>
     * </ol>
     * <p>Headers and cells are sanitized into one line and cut at the column width without splitting a
     * wide character. The region may extend beyond the buffer; the part outside is clipped, and the
     * cell functions are called only for rows that are drawn and columns with a width. Nothing is drawn
     * outside the region, the buffer's cursor is not touched, no listener is called and the rows and
     * selection are not changed. Rendering the same state twice produces the same cells.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public void render(ScreenBuffer screen) {
     *     Theme theme = AetherContext.current().theme();
     *     table.render(screen, new Region(0, 2, screen.width(), Math.max(0, screen.height() - 2)), theme);
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Updates only presentation state - the visible window, the region used for mouse events and
     * the page size. If a cell function throws or returns {@code null}, the cells before it are already
     * drawn and the presentation state is already updated.</p>
     *
     * <h4>Performance Notes</h4>
     * <p>Linear in the number of columns plus the drawn cells times the length of their text,
     * independent of the number of rows.</p>
     *
     * @param screen the buffer to draw into; must not be {@code null}
     * @param region the cells the table occupies, header included; must not be {@code null}
     * @param theme  the theme whose colors the table is drawn with; must not be {@code null}
     * @throws NullPointerException if {@code screen}, {@code region} or {@code theme} is {@code null},
     *                              checked in that order, the message naming the parameter; or if a
     *                              cell function returns {@code null}, with the message
     *                              {@code "cell returned null"}
     */
    public void render(@NotNull final ScreenBuffer screen, @NotNull final Region region,
                       @NotNull final Theme theme) {
        Objects.requireNonNull(screen, "screen");
        Objects.requireNonNull(region, "region");
        Objects.requireNonNull(theme, "theme");
        this.layout = region;
        this.pageRows = Math.max(0, region.height() - 1);
        if (region.isEmpty()) {
            return;
        }
        final Style base = theme.baseStyle();
        screen.fill(region.x(), region.y(), region.width(), region.height(), new Cell(" ", base));
        final int[] widths = columnWidths(this.widthSpecs, region.width());
        if (region.y() < screen.height()) {
            final Style header = base.withBold(true);
            screen.fill(region.x(), region.y(), region.width(), 1, new Cell(" ", header));
            long start = 0;
            for (int column = 0; column < widths.length; column++) {
                if (widths[column] > 0 && start < region.width()) {
                    ClippedText.draw(screen, region.x() + (int) start, region.y(),
                            (int) Math.min(widths[column], region.width() - start),
                            this.columns.get(column).header(), header);
                }
                start += widths[column] + 1L;
            }
        }
        final List<R> shown = this.rows;
        final int size = shown.size();
        final int first = RowNavigation.scrollTop(this.top, this.selected, size, this.pageRows);
        this.top = first;
        for (int line = 0; line < this.pageRows && (long) first + line < size
                && (long) region.y() + 1 + line < screen.height(); line++) {
            final int index = first + line;
            final int y = region.y() + 1 + line;
            Style style = base;
            if (index == this.selected) {
                style = base.withForeground(theme.accent());
                style = this.focused ? style.withReverse(true) : style.withBold(true);
                screen.fill(region.x(), y, region.width(), 1, new Cell(" ", style));
            }
            final R row = shown.get(index);
            long start = 0;
            for (int column = 0; column < widths.length; column++) {
                if (widths[column] > 0 && start < region.width()) {
                    final String text = Objects.requireNonNull(this.columns.get(column).cell().apply(row),
                            "cell returned null");
                    ClippedText.draw(screen, region.x() + (int) start, y,
                            (int) Math.min(widths[column], region.width() - start), text, style);
                }
                start += widths[column] + 1L;
            }
        }
    }

    /**
     * Shares an available number of columns out among column width specifications.
     *
     * <p>One column is reserved as a gap between each pair of adjacent columns. Fixed columns are
     * served first, in declaration order, each with its width or what is left; the remainder is split
     * among the fill columns in proportion to their weights, rounded down, and the columns lost to
     * rounding are handed out one each to the fill columns in declaration order. The arithmetic is done
     * in {@code long}, so weights up to {@link Integer#MAX_VALUE} do not overflow.</p>
     *
     * <p>Package-private so the layout rule can be tested without rendering.</p>
     *
     * @param widths    the width specifications in column order; must not be {@code null} or empty and
     *                  must not contain {@code null}
     * @param available the number of columns to share out, gaps included; must not be negative
     * @return a fresh array with one width per specification, each at least {@code 0}; the widths sum to
     *         at most {@code max(0, available - (widths.size() - 1))}, and to exactly that when at least
     *         one fill column exists
     * @throws NullPointerException     if {@code widths} is {@code null}; the message is {@code "widths"}
     * @throws IllegalArgumentException if {@code available} is negative (message
     *                                  {@code "available must not be negative: <available>"}) or
     *                                  {@code widths} is empty (message {@code "widths must not be
     *                                  empty"}), checked in that order
     */
    @VisibleForTesting
    @Contract(pure = true)
    @NotNull
    static int[] columnWidths(@NotNull final List<ColumnWidth> widths,
                              @Range(from = 0, to = Integer.MAX_VALUE) final int available) {
        Objects.requireNonNull(widths, "widths");
        if (available < 0) {
            throw new IllegalArgumentException("available must not be negative: " + available);
        }
        if (widths.isEmpty()) {
            throw new IllegalArgumentException("widths must not be empty");
        }
        final int count = widths.size();
        final int[] result = new int[count];
        long remaining = Math.max(0L, available - (count - 1L));
        long totalWeight = 0;
        for (int index = 0; index < count; index++) {
            switch (widths.get(index)) {
                case ColumnWidth.Fixed(int columns) -> {
                    final long share = Math.min(columns, remaining);
                    result[index] = (int) share;
                    remaining -= share;
                }
                case ColumnWidth.Fill(int weight) -> totalWeight += weight;
            }
        }
        if (totalWeight == 0) {
            return result;
        }
        long handedOut = 0;
        for (int index = 0; index < count; index++) {
            switch (widths.get(index)) {
                case ColumnWidth.Fixed ignoredFixed -> {
                }
                case ColumnWidth.Fill(int weight) -> {
                    final long share = remaining * weight / totalWeight;
                    result[index] = (int) share;
                    handedOut += share;
                }
            }
        }
        long leftover = remaining - handedOut;
        for (int index = 0; index < count && leftover > 0; index++) {
            switch (widths.get(index)) {
                case ColumnWidth.Fixed ignoredFixed -> {
                }
                case ColumnWidth.Fill ignoredFill -> {
                    result[index]++;
                    leftover--;
                }
            }
        }
        return result;
    }

    /**
     * Handles a {@link KeyEvent.SpecialKey} following the key table.
     *
     * <p>Split from {@link #handleKey(KeyEvent)} so that the modifier check applies to every special
     * key in one place.</p>
     *
     * @param type      the special key; must not be {@code null}
     * @param modifiers the modifiers held; must not be {@code null}
     * @return the result of the key; never {@code null}
     * @throws NullPointerException if a listener returns {@code null}
     */
    @NotNull
    private DispatchResult handleSpecial(@NotNull final KeyEvent.SpecialKeyType type,
                                         @NotNull final Modifiers modifiers) {
        if (!modifiers.equals(Modifiers.NONE)) {
            return DispatchResult.ignored();
        }
        if (RowNavigation.isNavigation(type)) {
            return navigate(type);
        }
        if (type == KeyEvent.SpecialKeyType.ENTER) {
            return submit();
        }
        return DispatchResult.ignored();
    }

    /**
     * Moves the selection for a navigation key or wheel step.
     *
     * <p>An empty table consumes the key without doing anything. The page size is the number of body
     * rows of the last render and at least one.</p>
     *
     * @param type a navigation key; must not be {@code null}
     * @return the result of {@link #move(int)}, or {@link DispatchResult#consumed()} for an empty
     *         table; never {@code null}
     * @throws NullPointerException if the selection listener returns {@code null}
     */
    @NotNull
    private DispatchResult navigate(@NotNull final KeyEvent.SpecialKeyType type) {
        final int size = this.rows.size();
        if (size == 0) {
            return DispatchResult.consumed();
        }
        return move(RowNavigation.target(type, this.selected, size, Math.max(1, this.pageRows)));
    }

    /**
     * Selects an index and calls the selection listener if the selection moved.
     *
     * <p>The row and the listener are read before the call, and nothing is touched afterwards, so a
     * listener that changes this table re-entrantly is not undone.</p>
     *
     * @param index the index to select, in {@code [0, rows.size())}
     * @return {@link DispatchResult#consumed()}, or the listener's command as a consumed result if the
     *         selection moved and a listener is registered; never {@code null}
     * @throws NullPointerException if the selection listener returns {@code null}
     */
    @NotNull
    private DispatchResult move(final int index) {
        if (index == this.selected) {
            return DispatchResult.consumed();
        }
        this.selected = index;
        final Function<? super R, ? extends Cmd> listener = this.selectionListener;
        if (listener == null) {
            return DispatchResult.consumed();
        }
        final R row = this.rows.get(index);
        return DispatchResult.consumed(
                Objects.requireNonNull(listener.apply(row), "onSelectionChange listener returned null"));
    }

    /**
     * Calls the submit listener with the selected row.
     *
     * <p>The listener is read into a local before the call and nothing is touched afterwards.</p>
     *
     * @return the listener's command as a consumed result, or {@link DispatchResult#ignored()} if no
     *         submit listener is registered or the table is empty; never {@code null}
     * @throws NullPointerException if the listener returns {@code null}
     */
    @NotNull
    private DispatchResult submit() {
        final Function<? super R, ? extends Cmd> listener = this.submitListener;
        if (listener == null || this.selected < 0) {
            return DispatchResult.ignored();
        }
        return DispatchResult.consumed(Objects.requireNonNull(listener.apply(this.rows.get(this.selected)),
                "onSubmit listener returned null"));
    }

    /**
     * One column of a {@link Table}: its header, its width and how a row becomes the text of its cell.
     *
     * <p>The header is kept as given and sanitized into one line when it is drawn. The cell function is
     * called while rendering, once per drawn cell; the text it returns is sanitized and cut at the
     * column width the same way.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * Table.Column<Proc> pid = new Table.Column<>("PID", Table.ColumnWidth.fixed(7),
     *         proc -> Integer.toString(proc.pid()));
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable if the cell function is; a column may be shared between tables.</p>
     *
     * @param header the header text; must not be {@code null}, may be empty
     * @param width  the width specification; must not be {@code null}
     * @param cell   turns a row into the text of its cell; must not be {@code null}, must not return
     *               {@code null}
     * @param <R>    the type of the rows
     */
    public record Column<R>(@NotNull String header, @NotNull ColumnWidth width,
                            @NotNull Function<? super R, String> cell) {

        /**
         * Creates a column after checking that no component is {@code null}.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * new Table.Column<Dependency>("Version", Table.ColumnWidth.fixed(10), Dependency::version);
         * }</pre>
         *
         * @param header the header text; must not be {@code null}
         * @param width  the width specification; must not be {@code null}
         * @param cell   the cell function; must not be {@code null}
         * @throws NullPointerException if {@code header}, {@code width} or {@code cell} is {@code null},
         *                              checked in that order; the message names the component
         */
        public Column {
            Objects.requireNonNull(header, "header");
            Objects.requireNonNull(width, "width");
            Objects.requireNonNull(cell, "cell");
        }
    }

    /**
     * How wide a column of a {@link Table} is: a fixed number of terminal columns, or a weighted share
     * of what the fixed columns leave.
     *
     * <p>The hierarchy is closed: {@link Fixed} and {@link Fill} are the only kinds, so a
     * {@code switch} over a {@code ColumnWidth} needs no {@code default} branch. The sharing rules are
     * described in the class documentation of {@link Table}.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * List<Table.ColumnWidth> layout = List.of(
     *         Table.ColumnWidth.fixed(8),    // an ID column
     *         Table.ColumnWidth.fill(2),     // takes two thirds of the rest
     *         Table.ColumnWidth.fill(1));    // takes one third of the rest
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable; instances may be shared between threads.</p>
     */
    public sealed interface ColumnWidth permits ColumnWidth.Fixed, ColumnWidth.Fill {

        /**
         * Returns a fixed width of a number of terminal columns.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * Table.ColumnWidth pid = Table.ColumnWidth.fixed(7);
         * }</pre>
         *
         * @param columns the width in terminal columns; must be positive
         * @return a new {@link Fixed}; never {@code null}
         * @throws IllegalArgumentException if {@code columns} is not positive; the message is
         *                                  {@code "columns must be positive: <columns>"}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        static ColumnWidth fixed(@Range(from = 1, to = Integer.MAX_VALUE) final int columns) {
            return new Fixed(columns);
        }

        /**
         * Returns a weighted share of the columns the fixed columns leave.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * Table.ColumnWidth name = Table.ColumnWidth.fill(1);
         * }</pre>
         *
         * @param weight the weight relative to the other fill columns; must be positive
         * @return a new {@link Fill}; never {@code null}
         * @throws IllegalArgumentException if {@code weight} is not positive; the message is
         *                                  {@code "weight must be positive: <weight>"}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        static ColumnWidth fill(@Range(from = 1, to = Integer.MAX_VALUE) final int weight) {
            return new Fill(weight);
        }

        /**
         * A column that is a fixed number of terminal columns wide, or narrower if the region does not
         * have that many left.
         *
         * @param columns the width in terminal columns; positive
         */
        record Fixed(@Range(from = 1, to = Integer.MAX_VALUE) int columns) implements ColumnWidth {

            /**
             * Creates a fixed width after checking that it is positive.
             *
             * @param columns the width in terminal columns; must be positive
             * @throws IllegalArgumentException if {@code columns} is not positive; the message is
             *                                  {@code "columns must be positive: <columns>"}
             */
            public Fixed {
                if (columns < 1) {
                    throw new IllegalArgumentException("columns must be positive: " + columns);
                }
            }
        }

        /**
         * A column that takes a share of the columns the fixed columns leave, in proportion to its
         * weight among all fill columns.
         *
         * @param weight the weight; positive
         */
        record Fill(@Range(from = 1, to = Integer.MAX_VALUE) int weight) implements ColumnWidth {

            /**
             * Creates a fill width after checking that the weight is positive.
             *
             * @param weight the weight; must be positive
             * @throws IllegalArgumentException if {@code weight} is not positive; the message is
             *                                  {@code "weight must be positive: <weight>"}
             */
            public Fill {
                if (weight < 1) {
                    throw new IllegalArgumentException("weight must be positive: " + weight);
                }
            }
        }
    }
}
