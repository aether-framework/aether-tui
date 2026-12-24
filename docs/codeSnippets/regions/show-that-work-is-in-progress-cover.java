@Override
public Cmd onSuspend() {
    spinner.suspend();
    return Cmd.none();
}

@Override
public Cmd onResume() {
    return spinner.resume();
}

@Override
public Cmd onExit() {
    spinner.stop();
    return spinner.resume();
}
