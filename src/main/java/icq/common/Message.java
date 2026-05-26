package icq.common;

public record Message(
        String type,
        String from,
        String to,
        String body,
        long timestamp,
        boolean privateMessage
) {
    public Message(String type, String from, String to, String body, long timestamp) {
        this(type, from, to, body, timestamp, false);
    }
}
