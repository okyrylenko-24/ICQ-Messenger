package icq.common;

import java.io.IOException;
import java.io.Reader;

public final class WireIO {
    public static final int MAX_WIRE_CHARS = 15 * 1024 * 1024;

    private WireIO() {
    }

    public static String readLimitedLine(Reader reader) throws IOException, MessageTooLargeException {
        StringBuilder line = new StringBuilder();
        while (true) {
            int ch = reader.read();
            if (ch == -1) {
                return line.isEmpty() ? null : line.toString();
            }
            if (ch == '\n') {
                return line.toString();
            }
            if (ch == '\r') {
                continue;
            }
            if (line.length() >= MAX_WIRE_CHARS) {
                throw new MessageTooLargeException();
            }
            line.append((char) ch);
        }
    }

    public static class MessageTooLargeException extends Exception {
        public MessageTooLargeException() {
            super("Incoming message is too large.");
        }
    }
}
