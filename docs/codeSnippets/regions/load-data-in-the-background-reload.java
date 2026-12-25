record Loaded(int request, List<String> titles) implements Msg { }

record LoadFailed(int request, Exception cause) implements Msg { }

private int lastRequest;

private Cmd load() {
    int request = ++lastRequest;
    status = "Loading, request " + request;
    return Cmd.run(source,
            loaded -> new Loaded(request, loaded),
            cause -> new LoadFailed(request, cause));
}

private void show(Loaded loaded) {
    if (loaded.request() == lastRequest) {
        titles = loaded.titles();
        status = "Answer " + loaded.request();
    }
}
