private static String read(ParsedArgs args) {
    String title = String.join(" ", args.values(TITLE));
    int minutes = args.value(MINUTES).orElseThrow();
    String due = args.value(DUE).map(LocalDate::toString).orElse("any day");
    String place = args.flag(FIRST) ? "first" : "last";
    return title + ", " + minutes + " minutes, " + due
            + ", " + place + ", tags " + args.values(TAG);
}
