package icq.server;

import icq.common.Message;
import icq.common.XmlProtocol;

import java.io.PrintWriter;
import java.net.Socket;

public record ClientSession(String key, String username, PrintWriter out, Socket socket) {

    public synchronized boolean sendFailed(Message message) {
        out.println(XmlProtocol.toXml(message));
        return out.checkError();
    }

    public void close() {
        try {
            socket.close();
        } catch (Exception ignored) {
        }
    }
}
