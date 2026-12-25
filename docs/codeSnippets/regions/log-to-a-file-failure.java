private static final Logger LOG = Logger.getLogger("tasks");

private Cmd load() {
    return Cmd.run(() -> Files.readAllLines(file), Loaded::new, Failed::new);
}

@Override
public Cmd update(Msg msg) {
    switch (msg) {
        case Loaded(List<String> titles) -> {
            LOG.info("loaded " + titles.size() + " tasks");
            status = titles.size() + " tasks";
        }
        case Failed(Exception reason) -> {
            LOG.log(Level.WARNING, "cannot load the tasks", reason);
            status = "Cannot load the tasks. Details: tasks.log";
        }
        case Msg.Input(KeyEvent key) when key.equals(CTRL_C) -> {
            return Cmd.quit();
        }
        default -> { }
    }
    return Cmd.none();
}
