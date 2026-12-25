private static LocalDate date(String text) {
    try {
        return LocalDate.parse(text);
    } catch (DateTimeParseException e) {
        throw new IllegalArgumentException(
                "expected a date such as 2026-12-31", e);
    }
}
