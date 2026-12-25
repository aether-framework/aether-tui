Cmd next = clock.update(
        new ClockProgram.Second(Instant.parse("2026-05-04T09:30:07Z")));
assertInstanceOf(Cmd.Tick.class, next);
assertEquals(Screens.expected("timer/clock.txt"),
        Screens.draw(20, 3, clock::render));
