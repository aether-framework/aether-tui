@Override
public Cmd onEnter(ViewContext context) {
    this.context = context;
    return Cmd.batch(focus.add(list), focus.add(input));
}
