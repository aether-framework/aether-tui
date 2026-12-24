static final OptionSpec.Flag FIRST = OptionSpec.flag("--first")
        .withDescription("put the task at the top");
static final OptionSpec.Value<Integer> MINUTES =
        OptionSpec.value("--minutes", Integer::parseInt)
                .withAliases("-m")
                .withDescription("how long it takes")
                .withDefault(15);
static final OptionSpec.Value<LocalDate> DUE =
        OptionSpec.value("--due", PlanCommand::date)
                .withLabel("date")
                .withDescription("the last day, such as 2026-12-31");
static final OptionSpec.Repeatable<String> TAG =
        OptionSpec.repeatable("--tag")
                .withDescription("a tag of the task");
static final PositionalSpec.Rest<String> TITLE =
        PositionalSpec.rest("title")
                .withDescription("the words of the task")
                .withRequired(true);
