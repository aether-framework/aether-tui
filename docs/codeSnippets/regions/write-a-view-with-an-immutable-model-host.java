private static ViewStack stackWith(ReloadView view) {
    ViewStack stack = new ViewStack();
    stack.push(new TeaViewHost<>(view));
    return stack;
}
