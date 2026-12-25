private final TabBar tabs = new TabBar();
private final List<ListWidget<String>> lists =
        List.of(new ListWidget<>(task -> task), new ListWidget<>(task -> task));
private final FocusRing focus = new FocusRing();
private ListWidget<String> shown = lists.getFirst();

public TabsView() {
    tabs.setTabs(List.of("Open", "Done"));
    tabs.onSelectionChange(this::show);
    lists.get(0).setItems(List.of("Buy milk", "Water the plants"));
    lists.get(1).setItems(List.of("Call Ada"));
}

private Cmd show(int tab) {
    Cmd removed = focus.remove(shown);
    shown = lists.get(tab);
    return Cmd.batch(removed, focus.add(shown));
}

@Override
public Cmd onEnter(ViewContext context) {
    return focus.isEmpty()
            ? Cmd.batch(focus.add(tabs), focus.add(shown))
            : Cmd.none();
}
