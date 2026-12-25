@Override
public Route<Event> route(Model model, Msg msg) {
    return switch (msg) {
        case Event event -> Route.update(event);
        case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                Route.handled(Cmd.quit());
        case Msg.Input(KeyEvent key) -> keys.actionFor(key)
                .map(Route::update)
                .orElseGet(Route::ignore);
        default -> Route.ignore();
    };
}

@Override
public Next<Model> update(Model model, Event event) {
    return switch (event) {
        case Event.Reload() when model.loading() -> Next.of(model);
        case Event.Reload() -> Next.of(
                new Model(model.tasks(), true, ""),
                Cmd.run(source, Event.Loaded::new,
                        e -> new Event.Failed(String.valueOf(e.getMessage()))));
        case Event.Loaded(var tasks) ->
                Next.of(new Model(List.copyOf(tasks), false, ""));
        case Event.Failed(String reason) ->
                Next.of(new Model(model.tasks(), false, reason));
        case Event.Close() -> Next.closing(model);
    };
}
