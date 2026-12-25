record Loaded(List<Task> tasks) implements Msg {
}

record Failed(String reason) implements Msg {
}

@Override
public Cmd onEnter(ViewContext context) {
    this.context = context;
    Cmd load = Cmd.run(loader, Loaded::new,
            failure -> new Failed(failure.toString()));
    return Cmd.batch(
            focus.add(list), focus.add(input), spinner.start(), load);
}
