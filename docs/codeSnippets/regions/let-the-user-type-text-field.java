private final TextInput title = new TextInput();
private final FocusRing focus = new FocusRing();
private String problem = "";

public AddTask() {
    title.setPlaceholder("What is there to do?");
    title.onSubmit(this::add);
    title.onChange(text -> {
        problem = "";
        return Cmd.none();
    });
}

private Cmd add(String text) {
    String task = text.strip();
    if (task.isEmpty()) {
        problem = "Type a title first";
    } else if (tasks.contains(task)) {
        problem = "This task exists already";
    } else {
        tasks.add(task);
        title.setText("");
    }
    return Cmd.none();
}
