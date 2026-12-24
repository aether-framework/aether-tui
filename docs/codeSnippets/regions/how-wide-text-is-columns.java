for (int row = 0; row < tasks.size(); row++) {
    Task task = tasks.get(row);
    String line = Columns.pad(task.title(), 16) + task.due();
    screen.putString(0, row, line, style);
}
