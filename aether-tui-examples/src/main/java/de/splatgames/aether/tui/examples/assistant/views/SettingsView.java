package de.splatgames.aether.tui.examples.assistant.views;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.assistant.session.Model;
import de.splatgames.aether.tui.examples.assistant.session.PermissionMode;
import de.splatgames.aether.tui.examples.assistant.session.Session;
import de.splatgames.aether.tui.examples.assistant.session.Setting;
import de.splatgames.aether.tui.examples.assistant.session.Settings;
import de.splatgames.aether.tui.examples.assistant.session.TodoItem;
import de.splatgames.aether.tui.examples.assistant.tools.Tool;
import de.splatgames.aether.tui.examples.assistant.tools.Toolbox;
import de.splatgames.aether.tui.examples.assistant.ui.Boxes;
import de.splatgames.aether.tui.examples.assistant.ui.Elapsed;
import de.splatgames.aether.tui.examples.assistant.ui.Line;
import de.splatgames.aether.tui.examples.assistant.ui.Palette;
import de.splatgames.aether.tui.examples.assistant.ui.Span;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Color;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.widgets.TextInput;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.time.Duration;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * The settings screen: a large panel with the tabs Status, Config, Usage and Stats.
 *
 * <p>The panel covers the lower part of the screen, up to {@link #MAX_HEIGHT} rows, with the
 * conversation still visible above it on a tall terminal. It opens on the tab the command asked for:
 * {@code /status}, {@code /config}, {@code /usage} or {@code /stats}.</p>
 *
 * <h2>Tabs</h2>
 * <ul>
 *   <li><b>Status</b> - version, working directory, model, permission mode, todos and whether each
 *       tool asks before it runs;</li>
 *   <li><b>Config</b> - a search field and the list of settings: the model, the permission mode and
 *       every {@link Setting}. Enter, or Space while the search is empty, changes the selected one
 *       to its next choice, and the change applies at once;</li>
 *   <li><b>Usage</b> - the context window as a bar, the tokens and their simulated cost;</li>
 *   <li><b>Stats</b> - the length of the session, the prompts, commands and streamed characters, and a
 *       bar per tool with how often it ran.</li>
 * </ul>
 *
 * <h2>Keys</h2>
 * <ul>
 *   <li>Left, Right, Tab and Shift+Tab switch tabs;</li>
 *   <li>Up, Down, Page Up, Page Down and the wheel select a setting or scroll a tab;</li>
 *   <li>on the Config tab, typing searches;</li>
 *   <li>Esc clears the search, or closes the screen.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Confined to the event loop thread, like every view and the session it shows.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class SettingsView implements View {

    /** The most rows the panel takes. */
    private static final int MAX_HEIGHT = 32;

    /** The width of the bars on the Usage and Stats tabs. */
    private static final int BAR_WIDTH = 40;

    /** The width of the label column on the Status, Usage and Stats tabs. */
    private static final int LABEL_WIDTH = 22;

    /** The text color of the selected tab, dark on the accent background. */
    @NotNull
    private static final Color SELECTED_TAB_TEXT = Color.rgb(24, 26, 31);

    /** The session the tabs show and the Config tab changes. */
    @NotNull
    private final Session session;

    /** The tools, for the permission overview on the Status tab. */
    @NotNull
    private final Toolbox toolbox;

    /** The clock for the session length. */
    @NotNull
    private final InstantSource clock;

    /** The search field of the Config tab. */
    @NotNull
    private final TextInput search = new TextInput();

    /** The tab shown. */
    @NotNull
    private Tab tab;

    /** The index of the selected row among the rows matching the search. */
    private int selected;

    /** The first visible row of the Config list, or the first visible line of another tab. */
    private int scroll;

    /** The number of content rows visible in the last frame. */
    private int visibleRows = 1;

    /** The context of the current stay; {@code null} while not on the stack. */
    @Nullable
    private ViewContext context;

    /**
     * Creates the screen.
     *
     * @param session the session to show and change; must not be {@code null}
     * @param toolbox the tools, for the Status tab; must not be {@code null}
     * @param clock   the clock for the session length; must not be {@code null}
     * @param tab     the tab to open on; must not be {@code null}
     * @throws NullPointerException if an argument is {@code null}
     */
    public SettingsView(@NotNull final Session session, @NotNull final Toolbox toolbox,
                        @NotNull final InstantSource clock, @NotNull final Tab tab) {
        this.session = Objects.requireNonNull(session, "session");
        this.toolbox = Objects.requireNonNull(toolbox, "toolbox");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.tab = Objects.requireNonNull(tab, "tab");
        this.search.setPlaceholder("Search settings…");
        this.search.onChange(text -> {
            this.selected = 0;
            this.scroll = 0;
            return Cmd.none();
        });
    }

    /**
     * Remembers the context and focuses the search field.
     *
     * @param context the context of this stay; must not be {@code null}
     * @return the command the focus change produces; never {@code null}
     */
    @Override
    @NotNull
    public Cmd onEnter(@NotNull final ViewContext context) {
        this.context = context;
        return this.search.onFocusGained();
    }

    /**
     * Handles keys, pastes and the wheel; lets every other message pass to the views below.
     *
     * @param msg the message; must not be {@code null}
     * @return consumed for input, ignored for everything else; never {@code null}
     */
    @Override
    @NotNull
    public DispatchResult handle(@NotNull final Msg msg) {
        if (!(msg instanceof Msg.Input(final InputEvent event))) {
            return DispatchResult.ignored();
        }
        return switch (event) {
            case KeyEvent key -> handleKey(key);
            case PasteEvent paste -> this.tab == Tab.CONFIG
                    ? this.search.handlePaste(paste)
                    : DispatchResult.consumed();
            case MouseEvent mouse -> {
                if (mouse.action() == MouseEvent.Action.SCROLL_UP) {
                    move(-1);
                } else if (mouse.action() == MouseEvent.Action.SCROLL_DOWN) {
                    move(1);
                }
                yield DispatchResult.consumed();
            }
            default -> DispatchResult.ignored();
        };
    }

    /**
     * Handles a key.
     *
     * @param key the key; must not be {@code null}
     * @return consumed, with the command a changed setting needs; never {@code null}
     */
    @NotNull
    private DispatchResult handleKey(@NotNull final KeyEvent key) {
        if (key instanceof KeyEvent.SpecialKey(final KeyEvent.SpecialKeyType type, final Modifiers modifiers)) {
            switch (type) {
                case ESCAPE -> {
                    if (this.tab == Tab.CONFIG && !this.search.text().isEmpty()) {
                        this.search.setText("");
                    } else {
                        close();
                    }
                    return DispatchResult.consumed();
                }
                case TAB -> {
                    switchTab(modifiers.shift() ? -1 : 1);
                    return DispatchResult.consumed();
                }
                case LEFT, RIGHT -> {
                    switchTab(type == KeyEvent.SpecialKeyType.LEFT ? -1 : 1);
                    return DispatchResult.consumed();
                }
                case UP, DOWN -> {
                    move(type == KeyEvent.SpecialKeyType.UP ? -1 : 1);
                    return DispatchResult.consumed();
                }
                case PAGE_UP, PAGE_DOWN -> {
                    final int page = Math.max(1, this.visibleRows - 1);
                    move(type == KeyEvent.SpecialKeyType.PAGE_UP ? -page : page);
                    return DispatchResult.consumed();
                }
                case ENTER -> {
                    return DispatchResult.consumed(this.tab == Tab.CONFIG ? changeSelected() : Cmd.none());
                }
                default -> {
                }
            }
        }
        if (this.tab != Tab.CONFIG) {
            return DispatchResult.consumed();
        }
        if (key instanceof KeyEvent.CharKey(final int codePoint, final Modifiers modifiers)
                && codePoint == ' ' && this.search.text().isEmpty()) {
            return DispatchResult.consumed(changeSelected());
        }
        final DispatchResult typed = this.search.handleKey(key);
        return typed.isConsumed() ? typed : DispatchResult.consumed();
    }

    /**
     * Switches to a neighboring tab, wrapping around at both ends.
     *
     * @param direction {@code -1} for the tab on the left, {@code 1} for the tab on the right
     */
    private void switchTab(final int direction) {
        final List<Tab> tabs = List.of(Tab.values());
        this.tab = tabs.get(Math.floorMod(tabs.indexOf(this.tab) + direction, tabs.size()));
        this.scroll = 0;
    }

    /**
     * Moves the selection on the Config tab, or scrolls another tab.
     *
     * @param delta the rows to move; negative values move up
     */
    private void move(final int delta) {
        if (this.tab == Tab.CONFIG) {
            final int count = rows().size();
            this.selected = count == 0 ? 0 : Math.clamp((long) this.selected + delta, 0, count - 1);
        } else {
            this.scroll = Math.max(0, this.scroll + delta);
        }
    }

    /**
     * Changes the selected setting to its next choice.
     *
     * @return {@link Cmd#none()}; the stack applies a changed mouse setting itself; never {@code null}
     */
    @NotNull
    private Cmd changeSelected() {
        final List<Row> rows = rows();
        if (this.selected < rows.size()) {
            rows.get(this.selected).change().run();
        }
        return Cmd.none();
    }

    /**
     * Closes the screen if it is on the stack.
     */
    private void close() {
        final ViewContext current = this.context;
        if (current != null) {
            current.close();
        }
    }

    /**
     * Returns the rows of the Config tab that match the search.
     *
     * @return the matching rows in their fixed order; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private List<Row> rows() {
        final Settings settings = this.session.settings();
        final List<Row> all = new ArrayList<>();
        all.add(new Row("Model", () -> this.session.model().displayName(), () -> {
            final List<Model> models = List.of(Model.values());
            this.session.setModel(models.get((models.indexOf(this.session.model()) + 1) % models.size()));
        }));
        all.add(new Row("Permission mode", () -> modeName(this.session.mode()), this.session::cycleMode));
        for (final Setting setting : Setting.values()) {
            all.add(new Row(setting.label(), () -> settings.value(setting)
                    + (!setting.isSwitch() && settings.isDefault(setting) ? " (default)" : ""),
                    () -> settings.cycle(setting)));
        }
        final String query = this.search.text().strip().toLowerCase(Locale.ROOT);
        return all.stream().filter(row -> row.label().toLowerCase(Locale.ROOT).contains(query)).toList();
    }

    /**
     * Asks for wheel reports while {@link Setting#MOUSE_SCROLL} is on.
     *
     * @return {@link MouseMode#BUTTONS} while the setting is on, {@link MouseMode#OFF} otherwise;
     *         never {@code null}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public MouseMode mouseMode() {
        return this.session.settings().isOn(Setting.MOUSE_SCROLL) ? MouseMode.BUTTONS : MouseMode.OFF;
    }

    /**
     * Returns {@code true}: the screen takes all input while shown.
     *
     * @return {@code true}
     */
    @Override
    @Contract(pure = true)
    public boolean isModal() {
        return true;
    }

    /**
     * Returns {@code false}: on a tall terminal the conversation stays visible above the panel.
     *
     * @return {@code false}
     */
    @Override
    @Contract(pure = true)
    public boolean isOpaque() {
        return false;
    }

    /**
     * Draws the panel: the accent rule, the tabs, the content of the current tab and the key hints.
     *
     * @param screen the full-screen buffer; must not be {@code null}
     */
    @Override
    public void render(@NotNull final ScreenBuffer screen) {
        final Theme theme = AetherContext.current().theme();
        final Palette palette = new Palette(theme);
        final int width = screen.width();
        final int height = Math.min(MAX_HEIGHT, screen.height());
        final int top = screen.height() - height;
        screen.fill(0, top, width, height, new Cell(" ", palette.base()));
        Line.of("─".repeat(width), palette.accent()).draw(screen, 0, top, width);
        if (height < 8 || width < 20) {
            Line.of("Terminal too small · esc to close", palette.muted()).draw(screen, 1, top + 1, width - 2);
            screen.hideCursor();
            return;
        }
        drawTabs(screen, palette, theme, top + 2, width);
        final Region content = new Region(2, top + 4, Math.max(0, width - 4), Math.max(1, height - 7));
        if (this.tab == Tab.CONFIG) {
            drawConfig(screen, palette, theme, content);
        } else {
            screen.hideCursor();
            drawLines(screen, palette, content, switch (this.tab) {
                case STATUS -> statusLines(palette);
                case USAGE -> usageLines(palette);
                case STATS -> statsLines(palette);
                case CONFIG -> List.of();
            });
        }
        final String hint = this.tab == Tab.CONFIG
                ? "←/→/tab to switch · ↑/↓ to select · enter to change · type to search · esc to close"
                : "←/→/tab to switch · ↑/↓ to scroll · esc to close";
        Line.of(hint, palette.muted()).draw(screen, 2, top + height - 1, width - 4);
    }

    /**
     * Draws the title and the tabs, with the current tab on the accent color.
     *
     * @param screen  the buffer; must not be {@code null}
     * @param palette the styles; must not be {@code null}
     * @param theme   the theme, for the accent; must not be {@code null}
     * @param row     the row
     * @param width   the screen width
     */
    private void drawTabs(@NotNull final ScreenBuffer screen, @NotNull final Palette palette,
                          @NotNull final Theme theme, final int row, final int width) {
        final List<Span> spans = new ArrayList<>();
        spans.add(new Span("Settings", palette.accent().withBold(true)));
        spans.add(new Span("  ", palette.base()));
        for (final Tab each : Tab.values()) {
            final Style style = each == this.tab
                    ? palette.base().withForeground(SELECTED_TAB_TEXT).withBackground(theme.accent()).withBold(true)
                    : palette.base();
            spans.add(new Span(" " + each.title() + " ", style));
            spans.add(new Span(" ", palette.base()));
        }
        new Line(spans).draw(screen, 2, row, width - 4);
    }

    /**
     * Draws the Config tab: the search field and the matching settings.
     *
     * @param screen  the buffer; must not be {@code null}
     * @param palette the styles; must not be {@code null}
     * @param theme   the theme, for the search field; must not be {@code null}
     * @param region  the content area; must not be {@code null}
     */
    private void drawConfig(@NotNull final ScreenBuffer screen, @NotNull final Palette palette,
                            @NotNull final Theme theme, @NotNull final Region region) {
        Boxes.box(screen, new Region(region.x(), region.y(), region.width(), 3), palette.muted(), palette.base(), "");
        Line.of("⌕ ", palette.muted()).draw(screen, region.x() + 2, region.y() + 1, 2);
        this.search.render(screen, new Region(region.x() + 4, region.y() + 1, Math.max(0, region.width() - 6), 1),
                theme);
        final List<Row> rows = rows();
        final int listTop = region.y() + 4;
        this.visibleRows = Math.max(1, region.height() - 5);
        this.selected = rows.isEmpty() ? 0 : Math.min(this.selected, rows.size() - 1);
        if (this.selected < this.scroll) {
            this.scroll = this.selected;
        } else if (this.selected >= this.scroll + this.visibleRows) {
            this.scroll = this.selected - this.visibleRows + 1;
        }
        this.scroll = Math.clamp(this.scroll, 0, Math.max(0, rows.size() - this.visibleRows));
        if (rows.isEmpty()) {
            Line.of("No settings match \"" + this.search.text().strip() + "\"", palette.muted())
                    .draw(screen, region.x() + 2, listTop, region.width() - 2);
            return;
        }
        int labelWidth = 0;
        for (final Row row : rows) {
            labelWidth = Math.max(labelWidth, row.label().length());
        }
        for (int i = 0; i < this.visibleRows && this.scroll + i < rows.size(); i++) {
            final int index = this.scroll + i;
            final Row row = rows.get(index);
            final boolean chosen = index == this.selected;
            final Style text = chosen ? palette.accent().withBold(true) : palette.base();
            new Line(List.of(new Span(chosen ? "❯ " : "  ", palette.accent()),
                    new Span(String.format("%-" + (labelWidth + 4) + "s", row.label()), text),
                    new Span(row.value().get(), chosen ? palette.accent() : palette.base())))
                    .draw(screen, region.x(), listTop + i, region.width());
        }
        final int below = rows.size() - this.scroll - this.visibleRows;
        if (below > 0) {
            Line.of("↓ " + below + " more below", palette.muted())
                    .draw(screen, region.x(), listTop + this.visibleRows, region.width());
        }
    }

    /**
     * Draws the lines of a text tab with scrolling.
     *
     * @param screen  the buffer; must not be {@code null}
     * @param palette the styles; must not be {@code null}
     * @param region  the content area; must not be {@code null}
     * @param lines   the lines of the tab; must not be {@code null}
     */
    private void drawLines(@NotNull final ScreenBuffer screen, @NotNull final Palette palette,
                           @NotNull final Region region, @NotNull final List<Line> lines) {
        this.visibleRows = Math.max(1, region.height() - 1);
        this.scroll = Math.clamp(this.scroll, 0, Math.max(0, lines.size() - this.visibleRows));
        for (int i = 0; i < this.visibleRows && this.scroll + i < lines.size(); i++) {
            lines.get(this.scroll + i).draw(screen, region.x(), region.y() + i, region.width());
        }
        final int below = lines.size() - this.scroll - this.visibleRows;
        if (below > 0) {
            Line.of("↓ " + below + " more below", palette.muted())
                    .draw(screen, region.x(), region.y() + this.visibleRows, region.width());
        }
    }

    /**
     * Builds the Status tab.
     *
     * @param palette the styles; must not be {@code null}
     * @return the lines; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private List<Line> statusLines(@NotNull final Palette palette) {
        final List<TodoItem> todos = this.session.todos();
        final long done = todos.stream().filter(todo -> todo.status() == TodoItem.Status.COMPLETED).count();
        final List<Line> lines = new ArrayList<>();
        lines.add(pair("Version", "0.1.0 (Aether TUI example)", palette));
        lines.add(pair("Working directory", this.session.workingDirectory().toString(), palette));
        lines.add(pair("Model", this.session.model().displayName() + " · " + this.session.model().description(),
                palette));
        lines.add(pair("Permission mode", modeName(this.session.mode()), palette));
        lines.add(pair("Todos", todos.isEmpty() ? "none" : done + " of " + todos.size() + " done", palette));
        lines.add(Line.EMPTY);
        lines.add(Line.of("Tools", palette.base().withBold(true)));
        for (final Tool tool : this.toolbox.tools()) {
            lines.add(new Line(List.of(new Span(String.format("  %-" + (LABEL_WIDTH - 2) + "s", tool.name()),
                    palette.muted()), permission(tool, palette))));
        }
        return lines;
    }

    /**
     * Describes when a tool runs without asking, as the Status tab shows it.
     *
     * @param tool    the tool; must not be {@code null}
     * @param palette the styles; must not be {@code null}
     * @return the description; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private Span permission(@NotNull final Tool tool, @NotNull final Palette palette) {
        final PermissionMode mode = this.session.mode();
        if (tool.readOnly()) {
            return new Span("read-only · runs without asking", palette.success());
        }
        if (mode == PermissionMode.PLAN) {
            return new Span("skipped in plan mode", palette.accent());
        }
        if (this.session.isAlwaysAllowed(tool.name()) || (tool.edits() && mode == PermissionMode.ACCEPT_EDITS)) {
            return new Span("allowed for this session", palette.highlight());
        }
        return new Span("asks before it runs", palette.base());
    }

    /**
     * Builds the Usage tab.
     *
     * @param palette the styles; must not be {@code null}
     * @return the lines; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private List<Line> usageLines(@NotNull final Palette palette) {
        final Model model = this.session.model();
        final int used = 100 - this.session.contextLeftPercent();
        final List<Line> lines = new ArrayList<>();
        lines.add(Line.of("Context", palette.base().withBold(true)));
        lines.add(bar(used, 100, palette).plus(new Span(String.format(Locale.ROOT, "  %d%% used · %,d of %,d tokens",
                used, Math.min(this.session.usage().total(), Session.contextWindow()), Session.contextWindow()),
                palette.muted())));
        lines.add(Line.EMPTY);
        lines.add(Line.of("Tokens", palette.base().withBold(true)));
        lines.add(pair("  Input", String.format(Locale.ROOT, "%,d", this.session.usage().inputTokens()), palette));
        lines.add(pair("  Output", String.format(Locale.ROOT, "%,d", this.session.usage().outputTokens()), palette));
        lines.add(Line.EMPTY);
        lines.add(Line.of("Cost (simulated)", palette.base().withBold(true)));
        lines.add(pair("  " + model.displayName(), String.format(Locale.ROOT,
                "$%.2f input · $%.2f output per million tokens", model.inputPricePerMillion(),
                model.outputPricePerMillion()), palette));
        lines.add(pair("  This session", String.format(Locale.ROOT, "$%.4f", model.cost(this.session.usage())),
                palette));
        return lines;
    }

    /**
     * Builds the Stats tab.
     *
     * @param palette the styles; must not be {@code null}
     * @return the lines; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private List<Line> statsLines(@NotNull final Palette palette) {
        final List<Line> lines = new ArrayList<>();
        lines.add(pair("Session length", Elapsed.format(Duration.between(this.session.startedAt(),
                this.clock.instant())), palette));
        lines.add(pair("Prompts", Integer.toString(this.session.promptCount()), palette));
        lines.add(pair("Slash commands", Integer.toString(this.session.commandCount()), palette));
        lines.add(pair("Characters streamed", String.format(Locale.ROOT, "%,d", this.session.streamedCharacters()),
                palette));
        lines.add(Line.EMPTY);
        lines.add(Line.of("Tool runs", palette.base().withBold(true)));
        final Map<String, Integer> runs = this.session.toolRuns();
        if (runs.isEmpty()) {
            lines.add(Line.of("  No tools have run yet. Ask me to explain a file.", palette.muted()));
            return lines;
        }
        final int most = runs.values().stream().mapToInt(Integer::intValue).max().orElse(1);
        for (final Map.Entry<String, Integer> run : runs.entrySet()) {
            lines.add(Line.of(String.format("  %-" + (LABEL_WIDTH - 2) + "s", run.getKey()), palette.muted())
                    .plus(bar(run.getValue(), most, palette).spans().toArray(Span[]::new))
                    .plus(new Span("  " + run.getValue(), palette.base())));
        }
        return lines;
    }

    /**
     * Builds a label and a value in two columns.
     *
     * @param label   the label; must not be {@code null}
     * @param value   the value; must not be {@code null}
     * @param palette the styles; must not be {@code null}
     * @return the line; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static Line pair(@NotNull final String label, @NotNull final String value,
                             @NotNull final Palette palette) {
        return new Line(List.of(new Span(String.format("%-" + LABEL_WIDTH + "s", label), palette.muted()),
                new Span(value, palette.base())));
    }

    /**
     * Builds a bar of {@link #BAR_WIDTH} cells, filled in proportion to a value.
     *
     * @param value   the value; clamped to {@code 0..max}
     * @param max     the value of a full bar; values below one count as one
     * @param palette the styles; must not be {@code null}
     * @return the bar; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static Line bar(final long value, final long max, @NotNull final Palette palette) {
        final long whole = Math.max(1, max);
        final int filled = (int) (Math.clamp(value, 0, whole) * BAR_WIDTH / whole);
        return new Line(List.of(new Span("█".repeat(filled), palette.accent()),
                new Span("░".repeat(BAR_WIDTH - filled), palette.muted())));
    }

    /**
     * Returns the name of a permission mode for the Status and Config tabs.
     *
     * @param mode the mode; must not be {@code null}
     * @return the name, such as {@code accept edits}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static String modeName(@NotNull final PermissionMode mode) {
        return mode.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    /**
     * A tab of the settings screen.
     */
    public enum Tab {

        /** The session's setup and the tools' permissions. */
        STATUS("Status"),

        /** The settings. */
        CONFIG("Config"),

        /** Context, tokens and cost. */
        USAGE("Usage"),

        /** Counters of the session. */
        STATS("Stats");

        /** The title shown in the tab bar. */
        @NotNull
        private final String title;

        /**
         * Creates a tab.
         *
         * @param title the title shown in the tab bar
         */
        Tab(@NotNull final String title) {
            this.title = title;
        }

        /**
         * Returns the title shown in the tab bar.
         *
         * @return the title; never {@code null}
         */
        @Contract(pure = true)
        @NotNull
        public String title() {
            return this.title;
        }
    }

    /**
     * One row of the Config tab.
     *
     * @param label  the name of the setting; never {@code null}
     * @param value  supplies the current value as shown; never {@code null}
     * @param change moves the setting to its next choice; never {@code null}
     */
    private record Row(@NotNull String label, @NotNull Supplier<String> value, @NotNull Runnable change) {
    }
}
