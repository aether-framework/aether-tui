private Cmd sortByMinutes() {
    Task selected = table.selectedRow().orElse(null);
    List<Task> sorted = table.rows().stream()
            .sorted(Comparator.comparingInt(Task::minutes))
            .toList();
    table.setRows(sorted);
    if (selected != null) {
        table.select(sorted.indexOf(selected));
    }
    return Cmd.none();
}
