package icq.client;

import icq.common.Message;
import icq.common.WireIO.MessageTooLargeException;
import icq.common.XmlProtocol;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import static icq.common.WireIO.readLimitedLine;

public class NetworkClient {
    private static final int CONNECT_TIMEOUT_MILLIS = 5000;

    private Socket socket;
    private PrintWriter out;
    private BufferedReader in;
    private String username;

    public synchronized boolean isConnected() {
        return socket != null && socket.isConnected() && !socket.isClosed();
    }

    public void connect(
            String host,
            int port,
            String requestedUsername,
            Runnable onConnected,
            Consumer<Message> onMessage,
            Consumer<String> onError,
            Runnable onDisconnected
    ) {
        Thread connector = new Thread(() -> {
            Socket newSocket = null;
            try {
                newSocket = new Socket();
                newSocket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MILLIS);
                newSocket.setSoTimeout(CONNECT_TIMEOUT_MILLIS);
                PrintWriter newOut = new PrintWriter(newSocket.getOutputStream(), true, StandardCharsets.UTF_8);
                BufferedReader newIn = new BufferedReader(new InputStreamReader(newSocket.getInputStream(), StandardCharsets.UTF_8));

                newOut.println(XmlProtocol.toXml(new Message("JOIN", requestedUsername, "SERVER", "", System.currentTimeMillis())));
                if (newOut.checkError()) {
                    throw new IOException("Could not send join request.");
                }
                String responseLine = readLimitedLine(newIn);
                if (responseLine == null) {
                    throw new IOException("Server closed the connection.");
                }
                Message response = XmlProtocol.fromXml(responseLine);
                if ("ERROR".equals(response.type())) {
                    throw new IOException(response.body());
                }
                if (!"JOIN_OK".equals(response.type())) {
                    throw new IOException("Unexpected server response: " + response.type());
                }
                newSocket.setSoTimeout(0);

                synchronized (this) {
                    socket = newSocket;
                    out = newOut;
                    in = newIn;
                    username = requestedUsername;
                }
                onConnected.run();
                startReaderThread(onMessage, onError, onDisconnected);
            } catch (Exception ex) {
                closeSocket(newSocket);
                onError.accept("Connect failed: " + ex.getMessage());
                onDisconnected.run();
            }
        }, "icq-client-connector");
        connector.setDaemon(true);
        connector.start();
    }

    public synchronized boolean send(Message message) {
        if (out == null) {
            return false;
        }
        out.println(XmlProtocol.toXml(message));
        if (out.checkError()) {
            close();
            return false;
        }
        return true;
    }

    public synchronized void disconnect() {
        if (out != null && username != null) {
            out.println(XmlProtocol.toXml(new Message("LEAVE", username, "SERVER", "", System.currentTimeMillis())));
        }
        close();
    }

    public synchronized void close() {
        out = null;
        in = null;
        closeSocket(socket);
        socket = null;
        username = null;
    }

    private void startReaderThread(Consumer<Message> onMessage, Consumer<String> onError, Runnable onDisconnected) {
        Thread reader = new Thread(() -> {
            try {
                String line;
                while ((line = readLimitedLine(currentReader())) != null) {
                    onMessage.accept(XmlProtocol.fromXml(line));
                }
            } catch (IOException | IllegalArgumentException | MessageTooLargeException ex) {
                onError.accept("Disconnected: " + ex.getMessage());
            } finally {
                close();
                onDisconnected.run();
            }
        }, "icq-client-reader");
        reader.setDaemon(true);
        reader.start();
    }

    private synchronized BufferedReader currentReader() throws IOException {
        if (in == null) {
            throw new IOException("Connection closed.");
        }
        return in;
    }

    private static void closeSocket(Socket socket) {
        if (socket == null) {
            return;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

}
