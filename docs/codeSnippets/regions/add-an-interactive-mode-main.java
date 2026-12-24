private static final Path FILE = Path.of("tasks.txt");

public static void main(String[] args) {
    int status;
    try {
        status = args.length > 0
                ? TasksCli.run(FILE, List.of(args), System.out, System.err)
                : openScreen();
    } catch (IOException e) {
        System.err.println(
                "error: " + PlainText.clean(e.toString(), 200));
        status = 1;
    }
    System.exit(status);
}
