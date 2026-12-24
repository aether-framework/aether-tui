private static final KeyEvent CTRL_C =
        new KeyEvent.CharKey('c', Modifiers.CONTROL);

@Override
public Cmd onEnter(ViewContext context) {
    this.context = context;
    return focus.contains(title) ? Cmd.none() : focus.add(title);
}

@Override
public DispatchResult handle(Msg msg) {
    if (msg instanceof Msg.Input(InputEvent event)) {
        if (event.equals(CTRL_C)) {
            context.close();
            return DispatchResult.consumed();
        }
        return focus.dispatch(event);
    }
    return DispatchResult.ignored();
}
