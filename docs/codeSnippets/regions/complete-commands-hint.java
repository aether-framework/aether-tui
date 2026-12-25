String hint() {
    return candidates.stream()
            .map(Candidate::display)
            .collect(Collectors.joining("  "));
}
