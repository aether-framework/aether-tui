/** Turns "tag add --help" into "help tag add". */
static List<String> helpFirst(
        CommandRegistry registry, List<String> args) {
    int help = args.indexOf("--help");
    int end = args.indexOf("--");
    if (help < 0 || (end >= 0 && end < help)) {
        return args;
    }
    try {
        // Correct as it is: --help is the value of an option here.
        var ignored = registry.parse(args);
        return args;
    } catch (CommandException _) {
        List<String> words = new ArrayList<>(List.of("help"));
        args.stream().takeWhile(word -> !word.startsWith("-"))
                .forEach(words::add);
        return words;
    }
}
