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
import de.splatgames.aether.tui.view.HoverTracker;
import de.splatgames.aether.tui.view.Hoverable;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.widgets.internal.ClippedText;
import de.splatgames.aether.tui.widgets.internal.GraphemeLine;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.function.IntFunction;

/**
 * A one-row strip of titled tabs with a single selected tab: switching by keyboard and mouse, a
 * highlight for the tab under the pointer, and a listener for selection changes.
 *
 * <p>A {@code TabBar} is a mutable component. It becomes a member of its view's {@link FocusRing},
 * which hands it keys while it has the focus; the view passes mouse events to
 * {@link #handleMouse(MouseEvent)} and calls {@link #render(ScreenBuffer, Region, Theme)} every frame
 * with the region the bar occupies. The bar only shows which tab is selected; the view draws the
 * content that belongs to it, and learns about a switch through
 * {@link #onSelectionChange(IntFunction)}, which receives the index of the new tab.</p>
 *
 * <h2>Layout</h2>
 * <p>Tabs are drawn in the first row of the region, from its left edge. Each tab is its title with
 * one space of padding on either side, and adjacent tabs are separated by one column in the base
 * style: the titles {@code "One"}, {@code "Two"} and {@code "Three"} occupy the columns
 * {@code [0, 5)}, {@code [6, 11)} and {@code [12, 19)}. The other rows of the region are filled with
 * the base style. A title is sanitized into a single line when it is set.</p>
 *
 * <h2>Overflow</h2>
 * <p>When the tabs do not fit, the bar scrolls by whole tabs so that the selected tab is visible:
 * the first tab drawn is moved right just far enough that the tabs from it to the selected one fit,
 * or left to the selected tab. When there is room again - the region grew, or an earlier tab was
 * selected - the bar moves back left as far as the tabs from the first drawn one to the last still
 * fit. A tab cut by the right edge of the region is drawn truncated and can be clicked on its drawn
 * cells; a title wider than the whole region is cut the same way. There are no overflow arrows.</p>
 *
 * <h2>Keys</h2>
 * <table class="striped">
 *   <caption>Keys a tab bar handles, all without modifiers; every other key is ignored</caption>
 *   <thead>
 *     <tr><th scope="col">Key</th><th scope="col">Action</th></tr>
 *   </thead>
 *   <tbody>
 *     <tr><td>Left, Right</td><td>select the previous or next tab, stopping at the ends</td></tr>
 *     <tr><td>Home, End</td><td>select the first or last tab</td></tr>
 *   </tbody>
 * </table>
 * <p>A handled key is consumed even when it changes nothing, also on a bar without tabs. Tab,
 * Shift+Tab, Enter, Up, Down, characters and the listed keys with any modifier are ignored, so the
 * ring uses Tab for traversal and Up and Down reach the view.</p>
 *
 * <h2>Mouse</h2>
 * <p>{@link #handleMouse(MouseEvent)} works on the layout of the last render:</p>
 * <ul>
 *   <li>every event - motion, press, release, drag, wheel - updates {@link #hoveredIndex()} to the
 *       tab under the pointer, or to none over a separator, the other rows or outside the region;</li>
 *   <li>a left button press on a tab selects it;</li>
 *   <li>the result is consumed for a left press on a tab, for any event inside the region, and for an
 *       event outside the region that ended a hover; otherwise it is ignored.</li>
 * </ul>
 * <p>Before the first render, and after {@link #setTabs(List)} until the next render, no position is
 * over a tab. The view's {@code mouseMode()} must be {@code BUTTONS} for clicks and
 * {@code ALL_MOTION} for the hover highlight to follow the pointer. A click does not move the
 * focus.</p>
 * <p>Because an event that only ends a hover outside the region is also consumed, a view with more
 * than one widget must not route on {@link DispatchResult#isConsumed()} alone: it would swallow the
 * next press on a widget below the bar until a motion event clears the hover first. Route on
 * {@link #contains(int, int)} instead, as the example below and {@link HoverTracker} both do.</p>
 *
 * <h2>Hover Tracking</h2>
 * <p>The bar also implements {@link Hoverable}, so it can be registered with a view's
 * {@link HoverTracker} beside other hoverable components. {@link #contains(int, int)} is the region of
 * the last render; {@link #onClick(MouseEvent)} selects the tab under a left press like
 * {@link #handleMouse(MouseEvent)}; {@link #onHoverExit()} ends the hover highlight. A tracker calls
 * its targets only when the pointer enters or leaves them, so motion from one tab to the next never
 * reaches the bar through the tracker: a view that wants the highlight to follow the pointer from tab
 * to tab also passes every mouse event to {@link #handleMouse(MouseEvent)}. Doing both is safe - a
 * press selects the tab once and calls the listener once, because the second call finds the tab
 * already selected. A listener running inside {@link #onClick(MouseEvent)} must not register with or
 * unregister from the calling tracker; the tracker throws {@link IllegalStateException}.</p>
 *
 * <h2>Styles</h2>
 * <ul>
 *   <li>the region, every unselected tab and the separators - {@code theme.baseStyle()};</li>
 *   <li>the selected tab while focused - the base style with the accent foreground and reverse video;
 *       while not focused - the accent foreground and bold;</li>
 *   <li>the hovered tab - its style above with underline.</li>
 * </ul>
 *
 * <h2>Listener</h2>
 * <p>{@link #onSelectionChange(IntFunction)} is called with the index of the newly selected tab when
 * a key or click moves the selection to another tab - not when it stays, and never for
 * {@link #select(int)} or {@link #setTabs(List)}. It is called synchronously from inside the handler,
 * after the selection has changed, and its command becomes the {@link DispatchResult.Consumed} the
 * handler returns. Nothing of the bar is read or written after the listener returns, so it may call
 * {@link #setTabs(List)} or {@link #select(int)}. A listener returning {@code null} makes the handler
 * throw {@link NullPointerException} with the message {@code "onSelectionChange listener returned
 * null"}; an exception thrown by the listener propagates; in both cases the selection stays moved.</p>
 *
 * <h2>Using It From a View</h2>
 * <pre>{@code
 * final class SettingsView implements View {
 *     private final TabBar tabs = new TabBar();
 *     private final ListWidget<String> general = new ListWidget<>(Function.identity());
 *     private final ListWidget<String> network = new ListWidget<>(Function.identity());
 *     private final FocusRing focus = new FocusRing();
 *
 *     SettingsView() {
 *         tabs.setTabs(List.of("General", "Network"));
 *         general.setItems(List.of("Theme", "Language"));
 *         network.setItems(List.of("Proxy", "Timeout"));
 *         tabs.onSelectionChange(index -> Cmd.batch(       // swap the content in the ring
 *                 focus.remove(index == 0 ? network : general),
 *                 focus.add(index == 0 ? general : network)));
 *     }
 *
 *     @Override
 *     public MouseMode mouseMode() {
 *         return MouseMode.ALL_MOTION;                     // hover needs motion events
 *     }
 *
 *     @Override
 *     public Cmd onEnter(ViewContext context) {
 *         return focus.isEmpty() ? Cmd.batch(focus.add(tabs), focus.add(general)) : Cmd.none();
 *     }
 *
 *     @Override
 *     public Cmd onSuspend() {
 *         return tabs.onHoverExit();                       // a covered view gets no more motion
 *     }
 *
 *     @Override
 *     public DispatchResult handle(Msg msg) {
 *         return switch (msg) {
 *             case Msg.Input(MouseEvent mouse) -> {
 *                 DispatchResult onBar = tabs.handleMouse(mouse);   // always sees the event, for hover
 *                 yield tabs.contains(mouse.x(), mouse.y()) ? onBar : content().handleMouse(mouse);
 *             }
 *             case Msg.Input(InputEvent event) -> focus.dispatch(event);
 *             default -> DispatchResult.ignored();
 *         };
 *     }
 *
 *     private ListWidget<String> content() {
 *         return tabs.selectedIndex().orElse(0) == 0 ? general : network;
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         Theme theme = AetherContext.current().theme();
 *         if (screen.height() >= 2) {
 *             tabs.render(screen, new Region(0, 0, screen.width(), 1), theme);
 *             content().render(screen, new Region(0, 1, screen.width(), screen.height() - 1), theme);
 *         }
 *     }
 * }
 * }</pre>
 *
 * <h2>Using It With a HoverTracker</h2>
 * <pre>{@code
 * hover.register(tabs);                                    // once, beside the view's other targets
 *
 * // in handle(Msg): the tracker for enter, exit and click, the bar for per-tab hover
 * if (msg instanceof Msg.Input(MouseEvent mouse)) {
 *     DispatchResult tracked = hover.handle(mouse);
 *     DispatchResult onBar = tabs.handleMouse(mouse);      // selects nothing twice
 *     Cmd tracker = tracked instanceof DispatchResult.Consumed(Cmd command) ? command : Cmd.none();
 *     Cmd bar = onBar instanceof DispatchResult.Consumed(Cmd command) ? command : Cmd.none();
 *     return tracked.isConsumed() || onBar.isConsumed()
 *             ? DispatchResult.consumed(Cmd.batch(tracker, bar))
 *             : DispatchResult.ignored();
 * }
 * }</pre>
 *
 * <h2>Performance Notes</h2>
 * <p>{@link #setTabs(List)} sanitizes and indexes every title, linear in their total length. Key and
 * mouse handling are linear in the number of tabs at most. {@link #render(ScreenBuffer, Region, Theme)}
 * is quadratic in the number of tabs for the overflow computation - negligible for the handful of
 * tabs a bar shows - plus linear in the drawn title text.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. A tab bar is confined to the thread that runs its view - in an application the
 * event loop thread. No thread check is made. Other threads post a message to the event loop instead
 * of calling it.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * TabBar tabs = new TabBar();
 * tabs.setTabs(List.of("Log", "Diff", "Branches"));
 * tabs.onSelectionChange(index -> Cmd.run(() -> repository.load(index), Loaded::new, Failed::new));
 *
 * ScreenBuffer screen = new ScreenBuffer(40, 1);
 * tabs.render(screen, new Region(0, 0, 40, 1), Theme.dark());
 * // " Log " at [0, 5), " Diff " at [6, 12), " Branches " at [13, 23)
 * DispatchResult clicked = tabs.handleMouse(
 *         new MouseEvent(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, 8, 0, Modifiers.NONE));
 * // "Diff" is selected; clicked carries the listener's Cmd.run
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Hoverable
 * @see HoverTracker
 * @see FocusRing
 * @since 0.1.0
 */
public final class TabBar implements Focusable, Hoverable {

    /**
     * The sanitized titles, an unmodifiable list made by {@link #setTabs(List)}.
     *
     * <p>Replaced as a whole. Confined to the event loop thread.</p>
     */
    @NotNull
    @Unmodifiable
    private List<String> titles = List.of();

    /**
     * The cluster and column index of every title, in the order of {@link #titles}.
     *
     * <p>Built once when the titles are set, so rendering does not measure them every frame.
     * Confined to the event loop thread.</p>
     */
    @NotNull
    @Unmodifiable
    private List<GraphemeLine> lines = List.of();

    /**
     * The index of the selected tab, or {@code -1} exactly while there are no tabs.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @Range(from = -1, to = Integer.MAX_VALUE)
    private int selected = -1;

    /**
     * The index of the tab under the pointer, or {@code -1} for none; always below the number of tabs.
     *
     * <p>Kept in sync with {@link #hoverColumn} and {@link #hoverRow} by
     * {@link #render(ScreenBuffer, Region, Theme)}, so that scrolling the tabs under a pointer that has
     * not moved still finds the right tab. Confined to the event loop thread.</p>
     */
    @Range(from = -1, to = Integer.MAX_VALUE)
    private int hovered = -1;

    /**
     * The column of the pointer position last reported by {@link #handleMouse(MouseEvent)}, or
     * {@code -1} while no position is known.
     *
     * <p>Set by every call to {@link #handleMouse(MouseEvent)}; cleared, together with
     * {@link #hoverRow}, by {@link #onHoverExit()} and {@link #setTabs(List)}. Recorded so that
     * {@link #render(ScreenBuffer, Region, Theme)} can re-derive {@link #hovered} for the tab now at
     * that position after the overflow scroll changes which tab a column belongs to. Confined to the
     * event loop thread.</p>
     */
    @Range(from = -1, to = Integer.MAX_VALUE)
    private int hoverColumn = -1;

    /**
     * The row of the pointer position last reported by {@link #handleMouse(MouseEvent)}; see
     * {@link #hoverColumn}.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @Range(from = -1, to = Integer.MAX_VALUE)
    private int hoverRow = -1;

    /**
     * The index of the first tab the last render drew.
     *
     * <p>Presentation state: kept between frames so the bar does not jump back while the selected tab
     * stays visible, and corrected by {@link #render(ScreenBuffer, Region, Theme)}. Confined to the
     * event loop thread.</p>
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    private int firstTab;

    /**
     * Whether this bar has the focus of its ring.
     *
     * <p>Confined to the event loop thread.</p>
     */
    private boolean focused;

    /**
     * The region of the last render, used by {@link #contains(int, int)} and to hit-test mouse events.
     *
     * <p>Empty before the first render and after {@link #setTabs(List)}. Confined to the event loop
     * thread.</p>
     */
    @NotNull
    private Region layout = new Region(0, 0, 0, 0);

    /**
     * The absolute screen column where each tab's drawn cells start in the last render, indexed by tab.
     *
     * <p>Together with {@link #spanEnds} the half-open span {@code [start, end)} of a tab; a tab that
     * was not drawn has {@code start == end}. Confined to the event loop thread.</p>
     */
    @NotNull
    private int[] spanStarts = new int[0];

    /**
     * The absolute screen column after each tab's drawn cells in the last render, indexed by tab.
     *
     * <p>See {@link #spanStarts}. Confined to the event loop thread.</p>
     */
    @NotNull
    private int[] spanEnds = new int[0];

    /**
     * The listener for selection changes; {@code null} while none is registered.
     *
     * <p>Confined to the event loop thread.</p>
     */
    @Nullable
    private IntFunction<? extends Cmd> selectionListener;

    /**
     * Creates a tab bar without tabs.
     *
     * <p>The bar has no selection, no hovered tab, no listener and is not focused.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TabBar tabs = new TabBar();
     * tabs.setTabs(List.of("Overview", "Details"));
     * }</pre>
     */
    public TabBar() {
    }

    /**
     * Returns the titles of the tabs.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TabBar tabs = new TabBar();
     * tabs.setTabs(List.of("a\tb"));
     * tabs.tabs();   // [a b]
     * }</pre>
     *
     * @return the unmodifiable sanitized titles in display order; empty if there are no tabs; never
     *         {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<String> tabs() {
        return this.titles;
    }

    /**
     * Replaces the tabs.
     *
     * <p>Each title is sanitized into a single line: line breaks and Tab become spaces, other control
     * characters are removed, unpaired surrogates become U+FFFD. The selection becomes: none for no
     * tabs; the first tab if there was no selection before; otherwise the previous index, clamped to
     * the last tab. The hover ends. No listener is called.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TabBar tabs = new TabBar();
     * tabs.setTabs(List.of("Inbox", "Sent", "Drafts"));
     * tabs.select(2);
     * tabs.setTabs(List.of("Inbox", "Sent"));
     * tabs.selectedIndex();   // OptionalInt[1]
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Mouse events hit no tab and {@link #contains(int, int)} is {@code false} until the next
     * render.</p>
     *
     * @param tabs the titles in display order; must not be {@code null} and must not contain
     *             {@code null}; may be empty
     * @throws NullPointerException if {@code tabs} is {@code null} (message {@code "tabs"}) or contains
     *                              {@code null}; the bar is unchanged in both cases
     */
    public void setTabs(@NotNull final List<String> tabs) {
        Objects.requireNonNull(tabs, "tabs");
        final List<String> copy = List.copyOf(tabs);
        final List<String> sanitized = new ArrayList<>(copy.size());
        final List<GraphemeLine> indexed = new ArrayList<>(copy.size());
        for (final String title : copy) {
            final String clean = GraphemeLine.sanitize(title);
            sanitized.add(clean);
            indexed.add(GraphemeLine.of(clean));
        }
        this.titles = List.copyOf(sanitized);
        this.lines = List.copyOf(indexed);
        final int size = sanitized.size();
        if (size == 0) {
            this.selected = -1;
        } else if (this.selected < 0) {
            this.selected = 0;
        } else {
            this.selected = Math.min(this.selected, size - 1);
        }
        this.hovered = -1;
        this.hoverColumn = -1;
        this.hoverRow = -1;
        this.layout = new Region(0, 0, 0, 0);
        this.spanStarts = new int[0];
        this.spanEnds = new int[0];
    }

    /**
     * Returns the index of the selected tab.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * int page = tabs.selectedIndex().orElse(0);
     * }</pre>
     *
     * @return the selected index, in {@code [0, tabs().size())}; empty exactly when there are no tabs;
     *         never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public OptionalInt selectedIndex() {
        return this.selected < 0 ? OptionalInt.empty() : OptionalInt.of(this.selected);
    }

    /**
     * Selects the tab at an index.
     *
     * <p>No listener is called, so a view that restores a saved tab does not trigger its own switch
     * logic. The bar scrolls on the next render so that the tab is visible.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * tabs.setTabs(List.of("Log", "Diff"));
     * tabs.select(savedTab);
     * }</pre>
     *
     * @param index the index to select, {@code 0 <= index < tabs().size()}
     * @throws IllegalArgumentException if {@code index} is out of range - always for a bar without tabs;
     *                                  the message is {@code "index out of range [0, <size>): <index>"}
     */
    public void select(@Range(from = 0, to = Integer.MAX_VALUE) final int index) {
        final int size = this.titles.size();
        if (index < 0 || index >= size) {
            throw new IllegalArgumentException("index out of range [0, " + size + "): " + index);
        }
        this.selected = index;
    }

    /**
     * Returns the index of the tab under the pointer.
     *
     * <p>Updated by {@link #handleMouse(MouseEvent)} and {@link #onClick(MouseEvent)}, cleared by
     * {@link #onHoverExit()} and {@link #setTabs(List)}, and re-derived by
     * {@link #render(ScreenBuffer, Region, Theme)} for the pointer position last reported to
     * {@link #handleMouse(MouseEvent)}, so an overflow scroll that moves the tabs without a new mouse
     * event still reports the tab actually under the pointer.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * boolean pointerOnBar = tabs.hoveredIndex().isPresent();
     * }</pre>
     *
     * @return the hovered index, in {@code [0, tabs().size())}; empty while the pointer is over no tab;
     *         never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public OptionalInt hoveredIndex() {
        return this.hovered < 0 ? OptionalInt.empty() : OptionalInt.of(this.hovered);
    }

    /**
     * Returns whether this bar has the focus.
     *
     * <p>The state follows {@link #onFocusGained()} and {@link #onFocusLost()} and decides the style of
     * the selected tab.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd none = tabs.onFocusGained();
     * tabs.isFocused();   // true
     * }</pre>
     *
     * @return {@code true} between {@link #onFocusGained()} and the next {@link #onFocusLost()}
     */
    @Contract(pure = true)
    public boolean isFocused() {
        return this.focused;
    }

    /**
     * Registers the listener called when the user selects another tab.
     *
     * <p>The listener receives the index of the newly selected tab and returns the command the switch
     * causes, which becomes the result of the handler. It replaces any listener registered before. It
     * is not called when the selection stays where it is, nor for {@link #select(int)} or
     * {@link #setTabs(List)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TabBar tabs = new TabBar().onSelectionChange(index -> {
     *     page = index;
     *     return Cmd.none();
     * });
     * }</pre>
     *
     * @param listener receives the new index and returns a command; must not be {@code null}, must not
     *                 return {@code null}
     * @return this bar, for chaining
     * @throws NullPointerException if {@code listener} is {@code null}; the message is
     *                              {@code "listener"}
     */
    @Contract("_ -> this")
    @NotNull
    public TabBar onSelectionChange(@NotNull final IntFunction<? extends Cmd> listener) {
        this.selectionListener = Objects.requireNonNull(listener, "listener");
        return this;
    }

    /**
     * Switches tabs for a key, following the key table in the class documentation.
     *
     * <p>The method does not depend on {@link #isFocused()}. Tab and Shift+Tab are always ignored, so a
     * {@link FocusRing} uses them for traversal.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * tabs.handleKey(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.RIGHT, Modifiers.NONE));   // consumed
     * tabs.handleKey(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.DOWN, Modifiers.NONE));    // ignored
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>If the listener returns {@code null} or throws, the selection is already moved.</p>
     *
     * @param key the key; must not be {@code null}
     * @return {@link DispatchResult#consumed()} for a handled key, a {@link DispatchResult.Consumed}
     *         carrying the listener's command if it was called, or {@link DispatchResult#ignored()};
     *         never {@code null}
     * @throws NullPointerException if {@code key} is {@code null} (message {@code "key"}), or the
     *                              listener returns {@code null} (message
     *                              {@code "onSelectionChange listener returned null"})
     */
    @Override
    @NotNull
    public DispatchResult handleKey(@NotNull final KeyEvent key) {
        Objects.requireNonNull(key, "key");
        return switch (key) {
            case KeyEvent.SpecialKey(KeyEvent.SpecialKeyType type, Modifiers modifiers) ->
                    modifiers.equals(Modifiers.NONE) ? handleSpecial(type) : DispatchResult.ignored();
            case KeyEvent.CharKey ignoredCharKey -> DispatchResult.ignored();
            case KeyEvent.FunctionKey ignoredFunctionKey -> DispatchResult.ignored();
        };
    }

    /**
     * Updates the hovered tab and selects a clicked tab, on the layout of the last render.
     *
     * <p>Every event sets {@link #hoveredIndex()} to the tab under the pointer, or to none. A left
     * button press on a tab then selects it. See "Mouse" in the class documentation for the
     * result.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (msg instanceof Msg.Input(MouseEvent mouse)) {
     *     DispatchResult onBar = tabs.handleMouse(mouse);
     *     if (onBar.isConsumed()) {
     *         return onBar;
     *     }
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>The hovered tab is updated before the listener runs; if the listener returns {@code null} or
     * throws, the hover and the selection are already changed.</p>
     *
     * @param event the mouse event; must not be {@code null}
     * @return a consumed result - carrying the listener's command if it was called - for a left press
     *         on a tab, for an event inside the region of the last render, or for an event that ended a
     *         hover; otherwise {@link DispatchResult#ignored()}; never {@code null}
     * @throws NullPointerException if {@code event} is {@code null} (message {@code "event"}), or the
     *                              listener returns {@code null} (message
     *                              {@code "onSelectionChange listener returned null"})
     */
    @NotNull
    public DispatchResult handleMouse(@NotNull final MouseEvent event) {
        Objects.requireNonNull(event, "event");
        this.hoverColumn = event.x();
        this.hoverRow = event.y();
        final int tab = tabAt(event.x(), event.y());
        final boolean hoverChanged = tab != this.hovered;
        this.hovered = tab;
        if (tab >= 0 && event.action() == MouseEvent.Action.PRESS && event.button() == MouseEvent.Button.LEFT) {
            return move(tab);
        }
        return this.layout.contains(event.x(), event.y()) || hoverChanged
                ? DispatchResult.consumed()
                : DispatchResult.ignored();
    }

    /**
     * Records that this bar has received the focus.
     *
     * <p>From now on the selected tab is drawn in reverse video. Calling it again changes nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd none = tabs.onFocusGained();   // without a FocusRing, the view calls it itself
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
     * Records that this bar is losing the focus.
     *
     * <p>From now on the selected tab is drawn bold instead of in reverse video. Calling it again
     * changes nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd none = tabs.onFocusLost();
     * tabs.isFocused();   // false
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
     * Returns whether a screen cell lies inside the region of the last render.
     *
     * <p>The whole region counts, separators and the rows below the tabs included, so a
     * {@link HoverTracker} treats the bar as one target. Before the first render and after
     * {@link #setTabs(List)} until the next render the result is {@code false}. Nothing changes.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * tabs.render(screen, new Region(0, 0, 40, 1), theme);
     * tabs.contains(39, 0);   // true
     * tabs.contains(40, 0);   // false
     * }</pre>
     *
     * @param x the column of the cell
     * @param y the row of the cell
     * @return {@code true} if the cell lies inside the region of the last render
     */
    @Override
    @Contract(pure = true)
    public boolean contains(final int x, final int y) {
        return this.layout.contains(x, y);
    }

    /**
     * Receives the notice that the pointer entered the bar; changes nothing.
     *
     * <p>A {@link HoverTracker} calls it without a position, so the bar cannot know which tab is
     * hovered; {@link #handleMouse(MouseEvent)} provides that.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd none = tabs.onHoverEnter();
     * }</pre>
     *
     * @return {@link Cmd#none()}; never {@code null}
     */
    @Override
    @NotNull
    public Cmd onHoverEnter() {
        return Cmd.none();
    }

    /**
     * Ends the hover highlight.
     *
     * <p>A {@link HoverTracker} calls it when the pointer leaves the bar. A view that uses the bar
     * without a tracker calls it from {@code View.onSuspend()}, because a covered view receives no
     * more motion events that would end the hover.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd onSuspend() {
     *     return tabs.onHoverExit();
     * }
     * }</pre>
     *
     * @return {@link Cmd#none()}; never {@code null}
     */
    @Override
    @NotNull
    public Cmd onHoverExit() {
        this.hovered = -1;
        this.hoverColumn = -1;
        this.hoverRow = -1;
        return Cmd.none();
    }

    /**
     * Handles a press a {@link HoverTracker} reports over the bar, exactly like
     * {@link #handleMouse(MouseEvent)}.
     *
     * <p>The hovered tab is updated, and a left button press on a tab selects it and calls the
     * listener. Because the second of two calls for the same press finds the tab already selected, a
     * view may pass the same event to the tracker and to {@link #handleMouse(MouseEvent)}. The listener
     * runs while the tracker notifies its target, so it must not register with or unregister from
     * that tracker, which would throw {@link IllegalStateException}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * hover.register(tabs);
     * DispatchResult result = hover.handle(mouse);   // calls tabs.onClick(mouse) for a press on the bar
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>If the listener returns {@code null} or throws, the hover and the selection are already
     * changed.</p>
     *
     * @param event the mouse event; must not be {@code null}
     * @return the listener's command if a tab was selected and a listener is registered, otherwise
     *         {@link Cmd#none()}; never {@code null}
     * @throws NullPointerException if {@code event} is {@code null} (message {@code "event"}), or the
     *                              listener returns {@code null} (message
     *                              {@code "onSelectionChange listener returned null"})
     */
    @Override
    @NotNull
    public Cmd onClick(@NotNull final MouseEvent event) {
        Objects.requireNonNull(event, "event");
        return switch (handleMouse(event)) {
            case DispatchResult.Consumed(Cmd command) -> command;
            case DispatchResult.Ignored ignoredResult -> Cmd.none();
        };
    }

    /**
     * Draws the tabs into a region of a screen buffer.
     *
     * <ol>
     *   <li>The region is remembered for {@link #contains(int, int)} and mouse hit testing, also when it
     *       is empty; the tab spans of the previous render are discarded.</li>
     *   <li>An empty region draws nothing.</li>
     *   <li>Every cell of the region is filled with a space in {@code theme.baseStyle()}. A bar without
     *       tabs draws nothing else.</li>
     *   <li>The first drawn tab is chosen so that the selected tab is visible (see "Overflow" in the
     *       class documentation).</li>
     *   <li>{@link #hoveredIndex()} is re-derived for the tab now at the pointer position last reported to
     *       {@link #handleMouse(MouseEvent)}, so a tab that the overflow scroll moves under a pointer that
     *       has not sent a new event is still found.</li>
     *   <li>From the left edge of the first row, each tab that starts inside the region is filled in its
     *       style for its width - cut at the right edge of the region - and its title is drawn after one
     *       column of padding, cut without splitting a wide character. One column in the base style
     *       separates adjacent tabs.</li>
     * </ol>
     * <p>The region may extend beyond the buffer; the part outside is clipped, and the spans are recorded
     * all the same. Nothing is drawn outside the region, the buffer's cursor is not touched, no listener
     * is called and the tabs and selection are not changed. Rendering the same state twice produces the
     * same cells.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public void render(ScreenBuffer screen) {
     *     Theme theme = AetherContext.current().theme();
     *     if (screen.height() > 0) {
     *         tabs.render(screen, new Region(0, 0, screen.width(), 1), theme);
     *     }
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Updates only presentation state - the first drawn tab, the region, the tab spans used for mouse
     * events and, from the last reported pointer position, {@link #hoveredIndex()}.</p>
     *
     * <h4>Performance Notes</h4>
     * <p>Quadratic in the number of tabs for choosing the first drawn tab, linear in the drawn title
     * text for drawing.</p>
     *
     * @param screen the buffer to draw into; must not be {@code null}
     * @param region the cells the bar occupies; the tabs use its first row; must not be {@code null}
     * @param theme  the theme whose colors the bar is drawn with; must not be {@code null}
     * @throws NullPointerException if {@code screen}, {@code region} or {@code theme} is {@code null},
     *                              checked in that order; the message names the parameter
     */
    public void render(@NotNull final ScreenBuffer screen, @NotNull final Region region,
                       @NotNull final Theme theme) {
        Objects.requireNonNull(screen, "screen");
        Objects.requireNonNull(region, "region");
        Objects.requireNonNull(theme, "theme");
        final int size = this.titles.size();
        this.layout = region;
        this.spanStarts = new int[size];
        this.spanEnds = new int[size];
        // Re-derived here, before the region- and tab-count early returns below, so a bar rendered
        // into an empty region or with no tabs never keeps a hover left over from a previous frame.
        this.hovered = tabAt(this.hoverColumn, this.hoverRow);
        if (region.isEmpty()) {
            return;
        }
        final Style base = theme.baseStyle();
        screen.fill(region.x(), region.y(), region.width(), region.height(), new Cell(" ", base));
        if (size == 0) {
            return;
        }
        final int width = region.width();
        int first = Math.min(this.firstTab, size - 1);
        if (this.selected < first) {
            first = this.selected;
        }
        while (first < this.selected && span(first, this.selected) > width) {
            first++;
        }
        while (first > 0 && span(first - 1, size - 1) <= width) {
            first--;
        }
        this.firstTab = first;
        long column = 0;
        for (int tab = first; tab < size && column < width; tab++) {
            final long available = width - column;
            final long tabWidth = tabWidth(tab);
            final int drawn = (int) Math.min(tabWidth, available);
            final int x = region.x() + (int) column;
            this.spanStarts[tab] = x;
            this.spanEnds[tab] = x + drawn;
            column += tabWidth + 1;
        }
        // Re-derived from the freshly computed spans, not carried over from the previous frame: an
        // overflow scroll moves the tabs under a pointer that has not sent a new mouse event since.
        this.hovered = tabAt(this.hoverColumn, this.hoverRow);
        for (int tab = first; tab < size && this.spanStarts[tab] != this.spanEnds[tab]; tab++) {
            final int x = this.spanStarts[tab];
            final int drawn = this.spanEnds[tab] - x;
            final long available = (long) width - (x - region.x());
            final Style style = tabStyle(tab, theme);
            screen.fill(x, region.y(), drawn, 1, new Cell(" ", style));
            if (available > 1) {
                ClippedText.draw(screen, x + 1, region.y(), (int) Math.min(tabWidth(tab) - 2, available - 1),
                        this.titles.get(tab), style);
            }
        }
    }

    /**
     * Handles a {@link KeyEvent.SpecialKey} without modifiers following the key table.
     *
     * <p>Lists every {@link KeyEvent.SpecialKeyType} constant, so a new constant is a compile error
     * here rather than silently handled.</p>
     *
     * @param type the special key; must not be {@code null}
     * @return the result of the key; never {@code null}
     * @throws NullPointerException if the listener returns {@code null}
     */
    @NotNull
    private DispatchResult handleSpecial(@NotNull final KeyEvent.SpecialKeyType type) {
        final int last = this.titles.size() - 1;
        return switch (type) {
            case LEFT -> last < 0 ? DispatchResult.consumed() : move(Math.max(0, this.selected - 1));
            case RIGHT -> last < 0 ? DispatchResult.consumed() : move(Math.min(last, this.selected + 1));
            case HOME -> last < 0 ? DispatchResult.consumed() : move(0);
            case END -> last < 0 ? DispatchResult.consumed() : move(last);
            case ENTER, TAB, BACKSPACE, ESCAPE, UP, DOWN, PAGE_UP, PAGE_DOWN, INSERT, DELETE ->
                    DispatchResult.ignored();
        };
    }

    /**
     * Selects a tab and calls the listener if the selection moved.
     *
     * <p>The listener is read before the call, and nothing is touched afterwards, so a listener that
     * changes this bar re-entrantly is not undone.</p>
     *
     * @param index the tab to select, in {@code [0, titles.size())}
     * @return {@link DispatchResult#consumed()}, or the listener's command as a consumed result if the
     *         selection moved and a listener is registered; never {@code null}
     * @throws NullPointerException if the listener returns {@code null}
     */
    @NotNull
    private DispatchResult move(final int index) {
        if (index == this.selected) {
            return DispatchResult.consumed();
        }
        this.selected = index;
        final IntFunction<? extends Cmd> listener = this.selectionListener;
        if (listener == null) {
            return DispatchResult.consumed();
        }
        return DispatchResult.consumed(
                Objects.requireNonNull(listener.apply(index), "onSelectionChange listener returned null"));
    }

    /**
     * Returns the tab whose drawn cells in the last render contain a screen cell.
     *
     * <p>Only the first row of the region carries tabs; the spans lie inside the region by
     * construction, so no separate region check is needed for the columns.</p>
     *
     * @param x the column of the cell
     * @param y the row of the cell
     * @return the index of the tab, or {@code -1} if the cell is over no drawn tab
     */
    @Contract(pure = true)
    @Range(from = -1, to = Integer.MAX_VALUE)
    private int tabAt(final int x, final int y) {
        if (this.layout.isEmpty() || y != this.layout.y()) {
            return -1;
        }
        for (int tab = 0; tab < this.spanStarts.length; tab++) {
            if (this.spanStarts[tab] <= x && x < this.spanEnds[tab]) {
                return tab;
            }
        }
        return -1;
    }

    /**
     * Returns the full width of a tab: its title and one column of padding on each side.
     *
     * @param tab the index of the tab, in {@code [0, titles.size())}
     * @return the width in columns, as a {@code long} so that sums of widths cannot overflow
     */
    @Contract(pure = true)
    private long tabWidth(final int tab) {
        return this.lines.get(tab).totalWidth() + 2L;
    }

    /**
     * Returns the width the tabs from one index to another need side by side, separators included.
     *
     * @param from the first tab, in {@code [0, to]}
     * @param to   the last tab, inclusive, below the number of tabs
     * @return the width in columns
     */
    @Contract(pure = true)
    private long span(final int from, final int to) {
        long total = to - (long) from;
        for (int tab = from; tab <= to; tab++) {
            total += tabWidth(tab);
        }
        return total;
    }

    /**
     * Returns the style a tab is drawn in.
     *
     * <p>The selection style depends on the focus, and the hovered tab adds underline to whatever style
     * it has, so hovering the selected tab keeps it recognizable as selected.</p>
     *
     * @param tab   the index of the tab
     * @param theme the theme to derive the style from; must not be {@code null}
     * @return the style; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private Style tabStyle(final int tab, @NotNull final Theme theme) {
        Style style = theme.baseStyle();
        if (tab == this.selected) {
            style = style.withForeground(theme.accent());
            style = this.focused ? style.withReverse(true) : style.withBold(true);
        }
        return tab == this.hovered ? style.withUnderline(true) : style;
    }
}
