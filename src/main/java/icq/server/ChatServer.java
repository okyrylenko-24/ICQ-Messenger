package icq.server;

import icq.common.ImageMessage;
import icq.common.Message;
import icq.common.WireIO.MessageTooLargeException;
import icq.common.XmlProtocol;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

import static icq.common.WireIO.readLimitedLine;

public class ChatServer {
    private static final Pattern USERNAME_PATTERN = Pattern.compile("[A-Za-z0-9_]{1,20}");
    private static final Set<String> RESERVED_NAMES = Set.of("ALL", "SERVER", "SYSTEM", "ORACLE", "DICE", "CLOCK");
    private static final String[] ORACLE_PREDICTIONS = {
            "Today you ship bug-free code.",
            "A hidden edge case will reveal itself.",
            "Your next refactor will feel magical.",
            "Tests are your best ally tonight."
    };

    private final int port;
    private final ServerLog logger;
    private final Map<String, ClientSession> clients = new ConcurrentHashMap<>();
    private volatile boolean running;
    private ServerSocket serverSocket;

    public ChatServer(int port, ServerLog logger) {
        this.port = port;
        this.logger = logger;
    }

    public synchronized boolean start() {
        if (running) {
            return true;
        }
        try {
            serverSocket = new ServerSocket(port);
        } catch (IOException | IllegalArgumentException ex) {
            logServer("Server failed to start on port " + port + ": " + ex.getMessage());
            return false;
        }
        running = true;
        Thread serverThread = new Thread(this::acceptLoop, "icq-server-main");
        serverThread.setDaemon(true);
        serverThread.start();
        return true;
    }

    public void stop() {
        running = false;
        tryCloseServer();
        clients.values().forEach(ClientSession::close);
        clients.clear();
        logServer("Server stopped.");
    }

    private void acceptLoop() {
        try (ServerSocket ss = serverSocket) {
            logServer("Server started on port " + port);
            while (running) {
                Socket socket = ss.accept();
                Thread clientThread = new Thread(() -> handleClient(socket), "icq-client-" + socket.getPort());
                clientThread.setDaemon(true);
                clientThread.start();
            }
        } catch (IOException ex) {
            if (running) {
                logServer("Server error: " + ex.getMessage());
            }
        } finally {
            running = false;
        }
    }

    private void handleClient(Socket socket) {
        String usernameKey = null;
        try (socket;
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8)) {

            String line;
            while ((line = readLimitedLine(in)) != null) {
                Message message;
                try {
                    message = XmlProtocol.fromXml(line);
                } catch (IllegalArgumentException ex) {
                    out.println(XmlProtocol.toXml(new Message("ERROR", "SERVER", "", "Invalid XML message.", System.currentTimeMillis())));
                    return;
                }
                switch (message.type()) {
                    case "JOIN" -> {
                        if (usernameKey != null) {
                            out.println(XmlProtocol.toXml(new Message("ERROR", "SERVER", "", "Already joined.", System.currentTimeMillis())));
                            return;
                        }
                        String requested = normalize(message.from());
                        String requestedKey = usernameKey(requested);
                        if (!isValidUsername(requested)) {
                            out.println(XmlProtocol.toXml(new Message("ERROR", "SERVER", requested, "Username invalid or taken.", System.currentTimeMillis())));
                            return;
                        }
                        ClientSession session = new ClientSession(requestedKey, requested, out, socket);
                        ClientSession old = clients.putIfAbsent(requestedKey, session);
                        if (old != null) {
                            out.println(XmlProtocol.toXml(new Message("ERROR", "SERVER", requested, "Username invalid or taken.", System.currentTimeMillis())));
                            return;
                        }
                        usernameKey = requestedKey;
                        if (session.sendFailed(new Message("JOIN_OK", "SERVER", requested, "Joined as " + requested + ".", System.currentTimeMillis()))) {
                            return;
                        }
                        String joined = requested + " joined chat.";
                        broadcast(new Message("SYSTEM", "SERVER", "ALL", joined, System.currentTimeMillis()));
                        logPublic(joined);
                        sendUserList();
                        logServer("User connected: " + requested);
                    }
                    case "CHAT" -> {
                        ClientSession sender = requireJoined(usernameKey, out);
                        if (sender == null) {
                            return;
                        }
                        processChat(sender, message);
                    }
                    case "COMMAND" -> {
                        ClientSession sender = requireJoined(usernameKey, out);
                        if (sender == null) {
                            return;
                        }
                        processCommand(sender, message);
                    }
                    case "LEAVE" -> {
                        disconnect(usernameKey);
                        return;
                    }
                    default -> out.println(XmlProtocol.toXml(new Message("ERROR", "SERVER", "", "Unknown message type.", System.currentTimeMillis())));
                }
            }
        } catch (MessageTooLargeException ex) {
            logServer("Client sent oversized message.");
        } catch (IOException ex) {
            logServer("Client error: " + ex.getMessage());
        } finally {
            if (usernameKey != null) {
                disconnect(usernameKey);
            }
        }
    }

    private void processChat(ClientSession sender, Message message) {
        String from = sender.username();
        String to = normalize(message.to());
        if (ImageMessage.isImagePayload(message.body()) && ImageMessage.decode(message.body()).isEmpty()) {
            sendOrDisconnect(sender, new Message("ERROR", "SERVER", sender.username(), "Invalid or unsupported image payload.", System.currentTimeMillis()));
            return;
        }
        if (to.isBlank() || "ALL".equalsIgnoreCase(to)) {
            broadcast(new Message("CHAT", from, "ALL", message.body(), System.currentTimeMillis()));
            logPublic(from + ": " + chatLogBody(message.body()));
            return;
        }

        ClientSession target = clients.get(usernameKey(to));
        if (target == null) {
            sendOrDisconnect(sender, new Message("ERROR", "SERVER", sender.username(), "User " + to + " is offline.", System.currentTimeMillis()));
            logServer(from + " tried to message offline user " + to);
            return;
        }
        if (target.key().equals(sender.key())) {
            sendOrDisconnect(sender, new Message("ERROR", "SERVER", sender.username(), "Cannot send a private message to yourself.", System.currentTimeMillis()));
            return;
        }
        Message direct = new Message("CHAT", from, target.username(), message.body(), System.currentTimeMillis(), true);
        sendOrDisconnect(target, direct);
        sendOrDisconnect(sender, direct);
        logPrivate(from, target.username(), from + " -> " + target.username() + ": " + chatLogBody(message.body()));
    }

    private static String chatLogBody(String body) {
        if (ImageMessage.isImagePayload(body)) {
            return ImageMessage.previewLabel(body);
        }
        return body == null ? "" : body;
    }

    private void processCommand(ClientSession sender, Message message) {
        String cmd = normalize(message.body());
        if ("/oracle".equalsIgnoreCase(cmd)) {
            String prediction = ORACLE_PREDICTIONS[ThreadLocalRandom.current().nextInt(ORACLE_PREDICTIONS.length)];
            sendOrDisconnect(sender, new Message("SYSTEM", "ORACLE", sender.username(), prediction, System.currentTimeMillis()));
            logServer(sender.username() + " consulted /oracle");
            return;
        }
        if ("/roll".equalsIgnoreCase(cmd)) {
            int value = ThreadLocalRandom.current().nextInt(1, 101);
            String rollText = sender.username() + " rolled " + value + "/100";
            broadcast(new Message("SYSTEM", "DICE", "ALL", rollText, System.currentTimeMillis()));
            logPublic(rollText);
            return;
        }
        if ("/time".equalsIgnoreCase(cmd)) {
            String now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            sendOrDisconnect(sender, new Message("SYSTEM", "CLOCK", sender.username(), "Server time: " + now, System.currentTimeMillis()));
            return;
        }
        if ("/users".equalsIgnoreCase(cmd)) {
            String users = String.join(", ", clients.values().stream()
                    .map(ClientSession::username)
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList());
            sendOrDisconnect(sender, new Message("SYSTEM", "SERVER", sender.username(), "Online: " + users, System.currentTimeMillis()));
            return;
        }
        sendOrDisconnect(sender, new Message("ERROR", "SERVER", sender.username(), "Unknown command: " + cmd, System.currentTimeMillis()));
    }

    private void broadcast(Message message) {
        clients.values().forEach(client -> sendOrDisconnect(client, message));
    }

    private void disconnect(String usernameKey) {
        if (usernameKey == null) {
            return;
        }
        ClientSession removed = clients.remove(usernameKey);
        if (removed != null) {
            removed.close();
            String left = removed.username() + " left chat.";
            broadcast(new Message("SYSTEM", "SERVER", "ALL", left, System.currentTimeMillis()));
            logPublic(left);
            sendUserList();
            logServer("User disconnected: " + removed.username());
        }
    }

    private void logServer(String line) {
        logger.append(ServerLog.serverSession(), ServerLog.timestamped(line));
    }

    private void logPublic(String line) {
        logger.append(ServerLog.publicSession(), ServerLog.timestamped(line));
    }

    private void logPrivate(String userA, String userB, String line) {
        logger.append(ServerLog.privateSessionKey(userA, userB), ServerLog.timestamped(line));
    }

    private void sendUserList() {
        String users = String.join(",", clients.values().stream()
                .map(ClientSession::username)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList());
        broadcast(new Message("USER_LIST", "SERVER", "ALL", users, System.currentTimeMillis()));
    }

    private ClientSession requireJoined(String usernameKey, PrintWriter out) {
        if (usernameKey == null) {
            out.println(XmlProtocol.toXml(new Message("ERROR", "SERVER", "", "Join required before sending messages.", System.currentTimeMillis())));
            return null;
        }
        ClientSession session = clients.get(usernameKey);
        if (session == null) {
            out.println(XmlProtocol.toXml(new Message("ERROR", "SERVER", "", "Session expired.", System.currentTimeMillis())));
        }
        return session;
    }

    private void sendOrDisconnect(ClientSession client, Message message) {
        if (client.sendFailed(message) && clients.remove(client.key(), client)) {
            client.close();
            logServer("Dropped unreachable user: " + client.username());
            sendUserList();
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean isValidUsername(String username) {
        return USERNAME_PATTERN.matcher(username).matches()
                && !RESERVED_NAMES.contains(username.toUpperCase(Locale.ROOT));
    }

    private static String usernameKey(String username) {
        return normalize(username).toLowerCase(Locale.ROOT);
    }

    private void tryCloseServer() {
        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
        }
    }
}
