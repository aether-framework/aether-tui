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

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Function;

/**
 * A vertical list of items with a single selection: keyboard and mouse selection, a scrolling
 * window that follows the selection, and listeners for selection changes and Enter.
 *
 * <p>A {@code ListWidget} is a mutable component. It becomes a member of its view's
 * {@link FocusRing}, which hands it keys while it has the focus; the view passes mouse events to
 * {@link #handleMouse(MouseEvent)} itself and calls {@link #render(ScreenBuffer, Region, Theme)}
 * every frame with the region the list occupies. Each item takes one row and is shown as the text
 * the label function gives for it. What the user does - moving to another item, choosing one with
 * Enter - is reported outward through {@link #onSelectionChange(Function)} and
 * {@link #onSubmit(Function)}, whose returned {@link Cmd} becomes the result of the key or mouse
 * event that caused it.</p>
 *
 * <h2>Selection</h2>
 * <p>A list without items has no selection. A list with items always has exactly one selected
 * item; there is no state with items but nothing selected. {@link #setItems(List)} keeps the
 * selected <em>index</em>, clamped to the new items, rather than the selected item, and selects the
 * first item when the list was empty before. {@link #select(int)} selects an index from code.</p>
 *
 * <h2>Keys</h2>
 * <table class="striped">
 *   <caption>Keys a list handles, all without modifiers; every other key is ignored</caption>
 *   <thead>
 *     <tr><th scope="col">Key</th><th scope="col">Action</th></tr>
 *   </thead>
 *   <tbody>
 *     <tr><td>Up, Down</td><td>select the previous or next item, stopping at the ends</td></tr>
 *     <tr><td>Home, End</td><td>select the first or last item</td></tr>
 *     <tr><td>Page Up, Page Down</td><td>move the selection by the number of rows the last render
 *         showed, at least one, stopping at the ends</td></tr>
 *     <tr><td>Enter</td><td>call the submit listener with the selected item; ignored if there is no
 *         submit listener or no item</td></tr>
 *   </tbody>
 * </table>
 * <p>A navigation key is consumed even when it changes nothing - Up on the first item, or any
 * navigation key in an empty list. The selection never wraps around. Everything else is ignored:
 * characters, function keys, Tab and Shift+Tab, Left, Right, and the listed keys with any modifier,
 * Shift included - so the ring uses Tab for focus traversal and a view's own bindings keep
 * working.</p>
 *
 * <h2>Mouse</h2>
 * <table class="striped">
 *   <caption>Mouse events a list handles inside the region of its last render</caption>
 *   <thead>
 *     <tr><th scope="col">Event</th><th scope="col">Action</th></tr>
 *   </thead>
 *   <tbody>
 *     <tr><td>left button press on an item</td><td>select that item</td></tr>
 *     <tr><td>left button press below the last item</td><td>consumed, nothing changes</td></tr>
 *     <tr><td>wheel up, wheel down</td><td>like Up and Down</td></tr>
 *   </tbody>
 * </table>
 * <p>Other buttons, releases, drags, motion and horizontal wheel steps are ignored, and so is every
 * event outside the region. The region is the one of the last render: before the first render,
 * and after {@link #setItems(List)} until the next render, every mouse event is ignored, so a click
 * never hits a row the user has not seen. The view's {@code mouseMode()} must be {@code BUTTONS} or
 * {@code ALL_MOTION} for clicks and wheel steps to arrive at all. A click does not move the focus; a
 * view that wants click-to-focus calls {@link FocusRing#focus(Focusable)} when the result is
 * consumed.</p>
 *
 * <h2>Scrolling</h2>
 * <p>When there are more items than rows, the list shows a window of them that follows the
 * selection. The window is sticky: it moves only when the selection would leave it, so moving inside
 * the visible rows does not scroll. When the items shrink or the region grows, the window moves up so
 * that no row is left empty at the bottom while items are hidden above. {@link #select(int)} and the
 * handlers do not move the window themselves; the next render does. {@link #scrollOffset()} reports
 * the first item the last render showed.</p>
 *
 * <h2>Styles</h2>
 * <ul>
 *   <li>the region and every unselected row - {@code theme.baseStyle()};</li>
 *   <li>the selected row while the list is focused - the base style with the theme's accent color
 *       as foreground and reverse video;</li>
 *   <li>the selected row while not focused - the base style with the accent foreground and
 *       bold.</li>
 * </ul>
 * <p>The selected row's style covers the full width of the region. Because reverse and bold are
 * attributes, the selection stays visible on a terminal that shows no colors.</p>
 *
 * <h2>Listeners</h2>
 * <ul>
 *   <li>{@link #onSelectionChange(Function)} - called when a key, click or wheel step moves the
 *       selection to another item, with the newly selected item; not when the selection stays where
 *       it is;</li>
 *   <li>{@link #onSubmit(Function)} - called for Enter, with the selected item.</li>
 * </ul>
 * <p>A listener is called synchronously, on the calling thread, from inside
 * {@link #handleKey(KeyEvent)} or {@link #handleMouse(MouseEvent)}, after the selection has changed.
 * Its command becomes the {@link DispatchResult.Consumed} the handler returns. Nothing of the list is
 * read or written after the listener returns, so the listener may call {@link #setItems(List)} or
 * {@link #select(int)}. A listener returning {@code null} makes the handler throw
 * {@link NullPointerException} with the message {@code "onSelectionChange listener returned null"}
 * or {@code "onSubmit listener returned null"}; an exception thrown by a listener propagates. In both
 * cases the selection stays moved. {@link #setItems(List)} and {@link #select(int)} never call a
 * listener. Registering a listener replaces the previous one.</p>
 *
 * <h2>Using It From a View</h2>
 * <pre>{@code
 * final class BranchView implements View {
 *     private final ListWidget<String> branches = new ListWidget<>(Function.identity());
 *     private final FocusRing focus = new FocusRing();
 *     private String status = "";
 *
 *     BranchView(List<String> names) {
 *         branches.setItems(names);
 *         branches.onSubmit(name -> {
 *             status = "checking out " + name;
 *             return Cmd.none();
 *         });
 *     }
 *
 *     @Override
 *     public MouseMode mouseMode() {
 *         return MouseMode.BUTTONS;                     // clicks and wheel steps
 *     }
 *
 *     @Override
 *     public Cmd onEnter(ViewContext context) {
 *         return focus.contains(branches) ? Cmd.none() : focus.add(branches);
 *     }
 *
 *     @Override
 *     public DispatchResult handle(Msg msg) {
 *         return switch (msg) {
 *             case Msg.Input(MouseEvent mouse) -> branches.handleMouse(mouse);   // rings ignore the mouse
 *             case Msg.Input(InputEvent event) -> focus.dispatch(event);
 *             default -> DispatchResult.ignored();
 *         };
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         Theme theme = AetherContext.current().theme();
 *         screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", theme.baseStyle()));
 *         if (screen.height() >= 2) {
 *             branches.render(screen, new Region(0, 0, screen.width(), screen.height() - 1), theme);
 *             screen.putString(0, screen.height() - 1, status, theme.baseStyle().withDim(true));
 *         }
 *     }
 * }
 * }</pre>
 *
 * <h2>Using It From a TeaView</h2>
 * <p>A {@link de.splatgames.aether.tui.view.TeaView} keeps the list beside its model and translates
 * what the list means into its own messages synchronously in {@code route}, before the list sees the
 * key:</p>
 * <pre>{@code
 * sealed interface FilesMsg extends Msg {
 *     record Open(Path file) implements FilesMsg { }
 * }
 *
 * record FilesModel(Optional<Path> opened) { }
 *
 * final class Files implements TeaView<FilesModel, FilesMsg> {
 *     private static final KeyEvent ENTER = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ENTER, Modifiers.NONE);
 *     private final ListWidget<Path> files = new ListWidget<>(path -> path.getFileName().toString());
 *     private final FocusRing focus = new FocusRing();
 *
 *     Files(List<Path> paths) {
 *         files.setItems(paths);
 *     }
 *
 *     @Override
 *     public Next<FilesModel> init(ViewContext context) {
 *         Cmd focused = focus.contains(files) ? Cmd.none() : focus.add(files);
 *         return Next.of(new FilesModel(Optional.empty()), focused);
 *     }
 *
 *     @Override
 *     public Route<FilesMsg> route(FilesModel model, Msg msg) {
 *         return switch (msg) {
 *             case FilesMsg own -> Route.update(own);
 *             case Msg.Input(KeyEvent key) when key.equals(ENTER) && files.selectedItem().isPresent() ->
 *                     Route.update(new FilesMsg.Open(files.selectedItem().get()));
 *             case Msg.Input(InputEvent event) -> Route.from(focus.dispatch(event));
 *             default -> Route.ignore();
 *         };
 *     }
 *
 *     @Override
 *     public Next<FilesModel> update(FilesModel model, FilesMsg msg) {
 *         return switch (msg) {
 *             case FilesMsg.Open(Path file) -> Next.of(new FilesModel(Optional.of(file)));
 *         };
 *     }
 *
 *     @Override
 *     public void render(FilesModel model, ScreenBuffer screen) {
 *         files.render(screen, new Region(0, 0, screen.width(), screen.height()),
 *                 AetherContext.current().theme());
 *     }
 * }
 * }</pre>
 *
 * <h2>Performance Notes</h2>
 * <p>{@link #setItems(List)} copies the list, linear in its size. Key and mouse handling are
 * constant time apart from the listener. {@link #render(ScreenBuffer, Region, Theme)} calls the label
 * function only for the rows it draws, so its cost is linear in the visible rows times the length of
 * their labels, whatever the number of items.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. A list is confined to the thread that runs its view - in an application the
 * event loop thread. No thread check is made. Other threads post a message to the event loop instead
 * of calling it.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * record Host(String name, String address) { }
 *
 * ListWidget<Host> hosts = new ListWidget<>(host -> host.name() + "  " + host.address());
 * hosts.setItems(List.of(new Host("build", "10.0.0.4"), new Host("cache", "10.0.0.7")));
 * hosts.onSubmit(host -> Cmd.run(() -> ssh.connect(host), Connected::new, Failed::new));
 *
 * hosts.handleKey(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.DOWN, Modifiers.NONE));
 * // hosts.selectedItem() is the "cache" host
 * DispatchResult submitted = hosts.handleKey(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ENTER, Modifiers.NONE));
 * // submitted carries the Cmd.run of the submit listener
 *
 * ScreenBuffer screen = new ScreenBuffer(40, 5);
 * hosts.render(screen, new Region(0, 0, 40, 5), Theme.dark());
 * }</pre>
 *
 * @param <T> the type of the items
 * @author Erik Pförtner
 * @see Focusable
 * @see FocusRing
 * @see Table
 * @since 0.1.0
 */
public final class ListWidget<T> implements Focusable {

    /**
     * The function that turns an item into the text of its row.
     *
     * <p>Called only while rendering, for the rows drawn.</p>
     */
    @NotNull
    private final Function<? super T, String> label;

    /**
     * The items, an unmodifiable copy made by {@link #setItems(List)}.
     *
     * <p>Replaced as a whole. Confined to the event loop thread.</p>
     */
    @NotNull
    @Unmodifiable
    private List<T> items = List.of();

    /**
     * The index of the selected item, or {@code -1} exactly while {@link #items} is empty.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @Range(from = -1, to = Integer.MAX_VALUE)
    private int selected = -1;

    /**
     * The index of the first item the last render showed.
     *
     * <p>Presentation state: kept between frames so the window is sticky, and corrected by
     * {@link #render(ScreenBuffer, Region, Theme)}. Also used to map a click to an item, so a click
     * hits the row the user saw. Confined to the event loop thread.</p>
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    private int top;

    /**
     * Whether this list has the focus of its ring.
     *
     * <p>Set by {@link #onFocusGained()} and cleared by {@link #onFocusLost()}. Confined to the event
     * loop thread.</p>
     */
    private boolean focused;

    /**
     * The region of the last render, used to hit-test mouse events.
     *
     * <p>Empty before the first render and after {@link #setItems(List)}, so that every mouse event is
     * ignored until the user has seen the rows. Confined to the event loop thread.</p>
     */
    @NotNull
    private Region layout = new Region(0, 0, 0, 0);

    /**
     * The height of the region of the last render, the step of Page Up and Page Down.
     *
     * <p>{@code 0} before the first render; the key handler uses at least one. Confined to the event
     * loop thread.</p>
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    private int pageRows;

    /**
     * The listener for selection changes; {@code null} while none is registered.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @Nullable
    private Function<? super T, ? extends Cmd> selectionListener;

    /**
     * The listener for Enter; {@code null} while none is registered, in which case Enter is ignored.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @Nullable
    private Function<? super T, ? extends Cmd> submitListener;

    /**
     * Creates an empty, unfocused list that shows each item as the text of a label function.
     *
     * <p>The list has no items, no selection and no listener. The label function is called while
     * rendering, once for each row drawn; the text it returns is sanitized into a single line and cut
     * at the width of the region.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ListWidget<Path> files = new ListWidget<>(path -> path.getFileName().toString());
     * ListWidget<String> names = new ListWidget<>(Function.identity());
     * }</pre>
     *
     * @param label turns an item into the text of its row; must not be {@code null}, must not return
     *              {@code null}
     * @throws NullPointerException if {@code label} is {@code null}; the message is {@code "label"}
     */
    public ListWidget(@NotNull final Function<? super T, String> label) {
        this.label = Objects.requireNonNull(label, "label");
    }

    /**
     * Returns the items.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ListWidget<String> list = new ListWidget<>(Function.identity());
     * list.setItems(List.of("a", "b"));
     * list.items();   // [a, b]
     * }</pre>
     *
     * @return the unmodifiable items in display order; empty if none are set; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<T> items() {
        return this.items;
    }

    /**
     * Replaces the items.
     *
     * <p>The list is copied, so later changes to the argument do not affect the list. The selection
     * becomes: none for no items; the first item if there was no selection before; otherwise the
     * previous index, clamped to the last item. The selected index is kept rather than the selected
     * item; a view that wants to keep the item calls {@link #select(int)} with its new index
     * afterwards. No listener is called.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ListWidget<String> processes = new ListWidget<>(Function.identity());
     * processes.setItems(List.of("init", "sshd", "java"));
     * processes.select(2);
     * processes.setItems(List.of("init", "sshd"));
     * processes.selectedIndex();   // OptionalInt[1]
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Mouse events are ignored until the next render, because the rows on screen no longer show the
     * items. The visible window is corrected by the next render.</p>
     *
     * @param items the new items in display order; must not be {@code null} and must not contain
     *              {@code null}; may be empty
     * @throws NullPointerException if {@code items} is {@code null} (message {@code "items"}) or
     *                              contains {@code null}; the list is unchanged in both cases
     */
    public void setItems(@NotNull final List<? extends T> items) {
        Objects.requireNonNull(items, "items");
        final List<T> copy = List.copyOf(items);
        this.items = copy;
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
     * Returns the index of the selected item.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * list.selectedIndex().ifPresent(index -> status = "item " + (index + 1) + " of " + list.items().size());
     * }</pre>
     *
     * @return the selected index, in {@code [0, items().size())}; empty exactly when there are no
     *         items; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public OptionalInt selectedIndex() {
        return this.selected < 0 ? OptionalInt.empty() : OptionalInt.of(this.selected);
    }

    /**
     * Returns the selected item.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Optional<Host> target = hosts.selectedItem();
     * }</pre>
     *
     * @return the selected item; empty exactly when there are no items; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<T> selectedItem() {
        return this.selected < 0 ? Optional.empty() : Optional.of(this.items.get(this.selected));
    }

    /**
     * Selects the item at an index.
     *
     * <p>No listener is called, so a listener may use this method without triggering itself. The
     * visible window is moved by the next render so that the selection is visible.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ListWidget<String> branches = new ListWidget<>(Function.identity());
     * branches.setItems(names);
     * branches.select(names.indexOf(currentBranch));
     * }</pre>
     *
     * @param index the index to select, {@code 0 <= index < items().size()}
     * @throws IllegalArgumentException if {@code index} is out of range - always for an empty list; the
     *                                  message is {@code "index out of range [0, <size>): <index>"}
     */
    public void select(@Range(from = 0, to = Integer.MAX_VALUE) final int index) {
        final int size = this.items.size();
        if (index < 0 || index >= size) {
            throw new IllegalArgumentException("index out of range [0, " + size + "): " + index);
        }
        this.selected = index;
    }

    /**
     * Returns the index of the first item the last render showed.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * int first = list.scrollOffset();
     * boolean moreAbove = first > 0;
     * }</pre>
     *
     * @return the first visible index; {@code 0} before the first render
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int scrollOffset() {
        return this.top;
    }

    /**
     * Returns whether this list has the focus.
     *
     * <p>The state follows {@link #onFocusGained()} and {@link #onFocusLost()}, which a
     * {@link FocusRing} calls. It decides the style of the selected row.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ListWidget<String> list = new ListWidget<>(Function.identity());
     * Cmd none = list.onFocusGained();
     * list.isFocused();   // true
     * }</pre>
     *
     * @return {@code true} between {@link #onFocusGained()} and the next {@link #onFocusLost()}
     */
    @Contract(pure = true)
    public boolean isFocused() {
        return this.focused;
    }

    /**
     * Registers the listener called when the user moves the selection to another item.
     *
     * <p>The listener receives the newly selected item and returns the command the change causes,
     * which becomes the result of the handler; {@link Cmd#none()} for nothing. It replaces any listener
     * registered before. It is not called when a key or click leaves the selection where it is, nor
     * for {@link #select(int)} or {@link #setItems(List)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ListWidget<Path> files = new ListWidget<Path>(path -> path.getFileName().toString())
     *         .onSelectionChange(path -> Cmd.run(() -> Files.readString(path), Preview::new, Failed::new));
     * }</pre>
     *
     * @param listener receives the newly selected item and returns a command; must not be {@code null},
     *                 must not return {@code null}
     * @return this list, for chaining
     * @throws NullPointerException if {@code listener} is {@code null}; the message is
     *                              {@code "listener"}
     */
    @Contract("_ -> this")
    @NotNull
    public ListWidget<T> onSelectionChange(@NotNull final Function<? super T, ? extends Cmd> listener) {
        this.selectionListener = Objects.requireNonNull(listener, "listener");
        return this;
    }

    /**
     * Registers the listener called when Enter is pressed on a non-empty list.
     *
     * <p>The listener receives the selected item and returns the command the submission causes, which
     * becomes the result of the handler. It replaces any listener registered before. While no submit
     * listener is registered, Enter is ignored and reaches the view.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ListWidget<String> menu = new ListWidget<>(Function.identity());
     * menu.setItems(List.of("Open", "Save", "Quit"));
     * menu.onSubmit(entry -> entry.equals("Quit") ? Cmd.quit() : Cmd.none());
     * }</pre>
     *
     * @param listener receives the selected item and returns a command; must not be {@code null}, must
     *                 not return {@code null}
     * @return this list, for chaining
     * @throws NullPointerException if {@code listener} is {@code null}; the message is
     *                              {@code "listener"}
     */
    @Contract("_ -> this")
    @NotNull
    public ListWidget<T> onSubmit(@NotNull final Function<? super T, ? extends Cmd> listener) {
        this.submitListener = Objects.requireNonNull(listener, "listener");
        return this;
    }

    /**
     * Moves the selection or submits it for a key, following the key table in the class
     * documentation.
     *
     * <p>The method does not depend on {@link #isFocused()}: a view may call it directly. Tab and
     * Shift+Tab are always ignored, so a {@link FocusRing} uses them for traversal.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ListWidget<String> list = new ListWidget<>(Function.identity());
     * list.setItems(List.of("a", "b", "c"));
     * list.handleKey(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.END, Modifiers.NONE));   // consumed, "c"
     * list.handleKey(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.NONE));   // ignored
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
     *     DispatchResult result = list.handleMouse(mouse);
     *     if (result instanceof DispatchResult.Consumed(Cmd command) && mouse.action() == MouseEvent.Action.PRESS) {
     *         return DispatchResult.consumed(Cmd.batch(command, focus.focus(list)));   // click-to-focus
     *     }
     *     return result;
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>If the selection listener returns {@code null} or throws, the selection is already moved.</p>
     *
     * @param event the mouse event; must not be {@code null}
     * @return {@link DispatchResult#ignored()} for an event outside the region of the last render or
     *         one the list does not handle; otherwise {@link DispatchResult#consumed()}, or a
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
        return switch (event.action()) {
            case PRESS -> {
                if (event.button() != MouseEvent.Button.LEFT) {
                    yield DispatchResult.ignored();
                }
                // Both terms are below Integer.MAX_VALUE, but their sum need not be.
                final long row = (long) this.top + (event.y() - region.y());
                yield row < this.items.size() ? move((int) row) : DispatchResult.consumed();
            }
            case SCROLL_UP -> navigate(KeyEvent.SpecialKeyType.UP);
            case SCROLL_DOWN -> navigate(KeyEvent.SpecialKeyType.DOWN);
            case RELEASE, DRAG, MOVE, SCROLL_LEFT, SCROLL_RIGHT -> DispatchResult.ignored();
        };
    }

    /**
     * Records that this list has received the focus.
     *
     * <p>From now on the selected row is drawn in reverse video. Calling it again changes
     * nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ListWidget<String> list = new ListWidget<>(Function.identity());
     * Cmd none = list.onFocusGained();   // without a FocusRing, the view calls it itself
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
     * Records that this list is losing the focus.
     *
     * <p>From now on the selected row is drawn bold instead of in reverse video. Calling it again
     * changes nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd none = list.onFocusLost();
     * list.isFocused();   // false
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
     * Draws the list into a region of a screen buffer.
     *
     * <ol>
     *   <li>The region is remembered for mouse hit testing and its height as the page size, also when
     *       it is empty.</li>
     *   <li>An empty region draws nothing and leaves the visible window unchanged.</li>
     *   <li>Every cell of the region is filled with a space in {@code theme.baseStyle()}.</li>
     *   <li>The visible window is moved, if needed, so that the selection lies inside the region (see
     *       "Scrolling" in the class documentation).</li>
     *   <li>Each visible item is drawn on its row from the left edge of the region: the selected row
     *       is first filled across the whole width in the selection style, then the label is drawn in
     *       the row's style, sanitized into one line and cut at the width of the region without
     *       splitting a wide character.</li>
     * </ol>
     * <p>The region may extend beyond the buffer; the part outside is clipped, and the label function
     * is called only for rows that are drawn - inside the region, inside the buffer, and holding an
     * item. Nothing is drawn outside the region, the buffer's cursor is not touched, no listener is
     * called and the items and selection are not changed. Rendering the same state twice produces the
     * same cells.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public void render(ScreenBuffer screen) {
     *     Theme theme = AetherContext.current().theme();
     *     screen.putString(0, 0, "Branches", theme.baseStyle().withBold(true));
     *     branches.render(screen, new Region(0, 1, screen.width(), Math.max(0, screen.height() - 1)), theme);
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Updates only presentation state - the visible window, the region used for mouse events and
     * the page size. If the label function throws or returns {@code null}, the rows above are already
     * drawn and the presentation state is already updated.</p>
     *
     * <h4>Performance Notes</h4>
     * <p>Linear in the number of drawn rows times the length of their labels, independent of the
     * number of items.</p>
     *
     * @param screen the buffer to draw into; must not be {@code null}
     * @param region the cells the list occupies, one row per item; must not be {@code null}
     * @param theme  the theme whose colors the list is drawn with; must not be {@code null}
     * @throws NullPointerException if {@code screen}, {@code region} or {@code theme} is {@code null},
     *                              checked in that order, the message naming the parameter; or if the
     *                              label function returns {@code null}, with the message
     *                              {@code "label returned null"}
     */
    public void render(@NotNull final ScreenBuffer screen, @NotNull final Region region,
                       @NotNull final Theme theme) {
        Objects.requireNonNull(screen, "screen");
        Objects.requireNonNull(region, "region");
        Objects.requireNonNull(theme, "theme");
        this.layout = region;
        this.pageRows = region.height();
        if (region.isEmpty()) {
            return;
        }
        final Style base = theme.baseStyle();
        screen.fill(region.x(), region.y(), region.width(), region.height(), new Cell(" ", base));
        final List<T> shown = this.items;
        final int size = shown.size();
        final int first = RowNavigation.scrollTop(this.top, this.selected, size, region.height());
        this.top = first;
        for (int row = 0; row < region.height() && (long) first + row < size
                && (long) region.y() + row < screen.height(); row++) {
            final int index = first + row;
            final int y = region.y() + row;
            Style style = base;
            if (index == this.selected) {
                style = base.withForeground(theme.accent());
                style = this.focused ? style.withReverse(true) : style.withBold(true);
                screen.fill(region.x(), y, region.width(), 1, new Cell(" ", style));
            }
            final String text = Objects.requireNonNull(this.label.apply(shown.get(index)), "label returned null");
            ClippedText.draw(screen, region.x(), y, region.width(), text, style);
        }
    }

    /**
     * Handles a {@link KeyEvent.SpecialKey} following the key table.
     *
     * <p>Split from {@link #handleKey(KeyEvent)} so that the modifier check applies to every special
     * key in one place: any modifier, Shift included, makes the key a shortcut for the view.</p>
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
     * <p>An empty list consumes the key without doing anything, so a navigation key never falls
     * through to the view just because the list happens to be empty. The page size is the height of
     * the last render and at least one, so Page Down before the first render moves by one.</p>
     *
     * @param type a navigation key; must not be {@code null}
     * @return the result of {@link #move(int)}, or {@link DispatchResult#consumed()} for an empty list;
     *         never {@code null}
     * @throws NullPointerException if the selection listener returns {@code null}
     */
    @NotNull
    private DispatchResult navigate(@NotNull final KeyEvent.SpecialKeyType type) {
        final int size = this.items.size();
        if (size == 0) {
            return DispatchResult.consumed();
        }
        return move(RowNavigation.target(type, this.selected, size, Math.max(1, this.pageRows)));
    }

    /**
     * Selects an index and calls the selection listener if the selection moved.
     *
     * <p>The item and the listener are read before the call, and nothing is touched afterwards, so a
     * listener that changes this list re-entrantly - replacing the items, for example - sees a
     * consistent state and is not undone.</p>
     *
     * @param index the index to select, in {@code [0, items.size())}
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
        final Function<? super T, ? extends Cmd> listener = this.selectionListener;
        if (listener == null) {
            return DispatchResult.consumed();
        }
        final T item = this.items.get(index);
        return DispatchResult.consumed(
                Objects.requireNonNull(listener.apply(item), "onSelectionChange listener returned null"));
    }

    /**
     * Calls the submit listener with the selected item.
     *
     * <p>The listener is read into a local before the call and nothing is touched afterwards, like in
     * {@link #move(int)}.</p>
     *
     * @return the listener's command as a consumed result, or {@link DispatchResult#ignored()} if no
     *         submit listener is registered or the list is empty; never {@code null}
     * @throws NullPointerException if the listener returns {@code null}
     */
    @NotNull
    private DispatchResult submit() {
        final Function<? super T, ? extends Cmd> listener = this.submitListener;
        if (listener == null || this.selected < 0) {
            return DispatchResult.ignored();
        }
        return DispatchResult.consumed(Objects.requireNonNull(listener.apply(this.items.get(this.selected)),
                "onSubmit listener returned null"));
    }
}
