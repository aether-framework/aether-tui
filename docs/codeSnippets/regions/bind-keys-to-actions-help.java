private String help() {
    List<KeyBinding<Supplier<Cmd>>> active = new ArrayList<>();
    if (list.isFocused()) {
        active.addAll(letters.bindings());
    }
    active.addAll(everywhere.bindings());
    return active.stream()
            .map(KeyBinding::description)
            .collect(Collectors.joining("  "));
}
