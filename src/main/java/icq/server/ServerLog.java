package icq.server;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@FunctionalInterface
public interface ServerLog {
    DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    void append(String sessionKey, String line);

    static String serverSession() {
        return "Server";
    }

    static String publicSession() {
        return "Public chat";
    }

    static String privateSessionKey(String userA, String userB) {
        String a = userA == null ? "" : userA.trim();
        String b = userB == null ? "" : userB.trim();
        if (a.compareTo(b) <= 0) {
            return a + " ↔ " + b;
        }
        return b + " ↔ " + a;
    }

    static String timestamped(String text) {
        return "[" + LocalDateTime.now().format(TIME) + "] " + text;
    }
}
