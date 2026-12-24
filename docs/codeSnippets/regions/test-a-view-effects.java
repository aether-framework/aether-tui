@Test
void controlCQuits() {
    stack.push(new TaskView(List::of));
    Cmd _ = stack.init();

    Cmd effect = stack.update(key('c', Modifiers.CONTROL));

    assertInstanceOf(Cmd.Quit.class, effect);
}

@Test
void showsWhyTheTasksAreMissing() {
    stack.push(new TaskView(() -> {
        throw new IOException("no such file");
    }));

    Cmd.Run<?> load = assertInstanceOf(Cmd.Run.class, stack.init());
    send(resultOf(load));

    String screen = Screens.draw(80, 3, stack::render);
    assertTrue(screen.contains("Cannot load the tasks"), screen);
}

private static <T> Msg resultOf(Cmd.Run<T> run) {
    try {
        return run.onSuccess().apply(run.work().call());
    } catch (Exception e) {
        return run.onFailure().apply(e);
    }
}
