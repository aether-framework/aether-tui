@Override
public Next<Model> init(ViewContext context) {
    return update(new Model(List.of(), false, ""), new Event.Reload());
}

@Override
public void render(Model model, ScreenBuffer screen) {
    Style style = AetherContext.current().theme().baseStyle();
    screen.fill(0, 0, screen.width(), screen.height(),
            new Cell(" ", style));
    String status = model.loading() ? "Loading" : model.error();
    screen.putString(0, 0, "Tasks  " + status, style);
    for (int row = 0; row < model.tasks().size(); row++) {
        screen.putString(0, row + 1, model.tasks().get(row), style);
    }
}
