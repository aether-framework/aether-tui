record Refresh(int run) implements Msg { }

private boolean paused;
private int run;
private int refreshes;

Cmd togglePause() {
    paused = !paused;
    run++;
    return paused ? Cmd.none() : nextRefresh();
}

Cmd refresh(Refresh msg) {
    if (msg.run() != run || paused) {
        return Cmd.none();
    }
    refreshes++;
    return nextRefresh();
}

private Cmd nextRefresh() {
    int current = run;
    return Cmd.every(Duration.ofSeconds(5), at -> new Refresh(current));
}
