private static final CommandSpec PLAN = Command.named("plan")
        .option(MINUTES)
        .positional(TITLE)
        .handler(context -> Cmd.none())
        .build();

public static void main(String[] args) {
    System.exit(run(List.of(args), System.out, System.err));
}

static int run(List<String> args, PrintStream out, PrintStream err) {
    try {
        ParsedArgs parsed = PLAN.parse(args);
        String title = String.join(" ", parsed.values(TITLE));
        int minutes = parsed.value(MINUTES).orElseThrow();
        out.println(PlainText.clean(title, 200) + ", " + minutes + " minutes");
        return 0;
    } catch (CommandException e) {
        err.println("error: " + PlainText.clean(e.getMessage(), 200));
        return 2;
    }
}
