for (int row = 0; row < tasks.size(); row++) {
    Task task = tasks.get(row);
    String line = String.format(
            Locale.ROOT, "%-16s%s", task.title(), task.due());
    screen.putString(0, row, line, style);
}
