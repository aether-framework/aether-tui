/** Replaces line breaks, escape characters, and other control characters. */
static String oneLine(String text) {
    return text.replaceAll("\\p{Cc}", "?");
}
