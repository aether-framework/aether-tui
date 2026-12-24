record NoticeExpired(int number) implements Msg { }

private String notice = "";
private int noticeNumber;

private Cmd show(String text) {
    int number = ++noticeNumber;
    notice = text;
    return Cmd.tick(Duration.ofSeconds(3), at -> new NoticeExpired(number));
}

private void expire(NoticeExpired expired) {
    if (expired.number() == noticeNumber) {
        notice = "";
    }
}
