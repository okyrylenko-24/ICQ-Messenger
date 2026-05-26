package icq.client;

import icq.common.ImageMessage;
import icq.common.Message;
import icq.client.ui.ChatBubbleCell;
import icq.client.ui.ConversationCell;
import icq.client.ui.UserRowCell;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.text.Text;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.BufferedWriter;
import java.io.File;
import java.io.ByteArrayInputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public class ClientController {
    private static final String GENERAL_ID = "ALL";
    private static final int MAX_CHAT_LINES_PER_CONVERSATION = 1000;

    private final ObservableList<Conversation> conversations = FXCollections.observableArrayList();
    private final ObservableList<UserRow> onlineUsers = FXCollections.observableArrayList();
    private final Map<String, Conversation> conversationById = new LinkedHashMap<>();
    private final NetworkClient networkClient = new NetworkClient();

    private FilteredList<ChatLine> filteredChatLines;
    @FXML private ListView<ChatLine> chatList;
    @FXML private ListView<Conversation> conversationList;
    @FXML private ListView<UserRow> userList;
    @FXML private TextField hostField;
    @FXML private TextField portField;
    @FXML private TextField userField;
    @FXML private TextField inputField;
    @FXML private TextField searchField;
    @FXML private Button connectBtn;
    @FXML private Button sendBtn;
    @FXML private Button clearBtn;
    @FXML private Button exportBtn;
    @FXML private Button imageBtn;
    @FXML private Label statusLabel;
    @FXML private Label countLabel;
    @FXML private Label chatHeaderLabel;
    @FXML private Label chatSubtitleLabel;
    @FXML private Label onlineCountLabel;
    @FXML private Text titleText;
    @FXML private SplitPane sideSplit;
    private Stage stage;
    private final StringProperty searchTerm = new SimpleStringProperty("");

    private String username;
    private Conversation activeConversation;

    @FXML
    private void initialize() {
        Conversation general = getOrCreateConversation(GENERAL_ID, true);
        activeConversation = general;

        filteredChatLines = new FilteredList<>(activeConversation.lines, line -> true);
        chatList.setItems(filteredChatLines);
        chatList.setCellFactory(list -> new ChatBubbleCell());

        conversationList.setItems(conversations);
        conversationList.setCellFactory(list -> new ConversationCell(conversationList, () -> activeConversation));
        conversationList.setOnMouseClicked(e -> {
            if (e.getButton() != MouseButton.PRIMARY) {
                return;
            }
            Conversation picked = conversationList.getSelectionModel().getSelectedItem();
            if (picked != null && picked != activeConversation) {
                selectConversation(picked);
            }
        });

        userField.setText("user" + (int) (Math.random() * 1000));
        chatHeaderLabel.setText(general.title());
        chatSubtitleLabel.setText(general.subtitle());

        userList.setItems(onlineUsers);
        userList.setCellFactory(list -> new UserRowCell(name -> conversationById.containsKey(conversationKey(name))));
        userList.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2) {
                UserRow row = userList.getSelectionModel().getSelectedItem();
                if (row != null) {
                    openPrivateChat(row.name());
                }
            }
        });

        updateComposerPrompt();
        animateTitlePulse(titleText);
        sideSplit.setDividerPositions(0.48);

        connectBtn.setOnAction(e -> connect());
        sendBtn.setOnAction(e -> send());
        clearBtn.setOnAction(e -> clearActiveConversation());
        exportBtn.setOnAction(e -> exportChat());
        imageBtn.setOnAction(e -> pickAndSendImage());
        inputField.setOnAction(e -> send());
        inputField.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.TAB) {
                inputField.appendText("    ");
                e.consume();
            }
        });
        searchField.textProperty().addListener((obs, oldV, newV) -> {
            searchTerm.set(newV == null ? "" : newV.trim().toLowerCase(Locale.ROOT));
            applyFilter();
        });

        conversationList.getSelectionModel().select(general);
    }

    public void setStage(Stage stage) {
        this.stage = stage;
        stage.setOnCloseRequest(e -> disconnectFromServer());
    }

    private Conversation getOrCreateConversation(String targetId, boolean general) {
        String displayId = general ? GENERAL_ID : safeName(targetId, "Unknown");
        String key = general ? GENERAL_ID : conversationKey(displayId);
        Conversation existing = conversationById.get(key);
        if (existing != null) {
            return existing;
        }
        Conversation created = new Conversation(displayId, general);
        conversationById.put(key, created);
        if (general) {
            conversations.add(0, created);
        } else {
            int insertAt = 1;
            for (int i = 1; i < conversations.size(); i++) {
                if (created.targetId.compareToIgnoreCase(conversations.get(i).targetId) < 0) {
                    insertAt = i;
                    break;
                }
                insertAt = i + 1;
            }
            conversations.add(Math.min(insertAt, conversations.size()), created);
        }
        return created;
    }

    private void selectConversation(Conversation conversation) {
        if (conversation == null) {
            return;
        }
        activeConversation = conversation;
        conversation.unread = 0;

        filteredChatLines = new FilteredList<>(conversation.lines, line -> true);
        applyFilter();
        chatList.setItems(filteredChatLines);

        chatHeaderLabel.setText(conversation.title());
        chatSubtitleLabel.setText(conversation.subtitle());
        updateComposerPrompt();
        updateCountLabel();
        refreshConversationList();
        scrollChatToEnd();
    }

    private void syncListSelection(Conversation conversation) {
        if (conversation != null && conversations.contains(conversation)) {
            conversationList.getSelectionModel().select(conversation);
        }
    }

    private void refreshConversationList() {
        conversationList.refresh();
        syncListSelection(activeConversation);
    }

    private void openPrivateChat(String peer) {
        if (peer == null || peer.isBlank() || peer.equalsIgnoreCase(username)) {
            return;
        }
        Conversation dm = getOrCreateConversation(peer, false);
        selectConversation(dm);
        inputField.requestFocus();
    }

    private void connect() {
        if (networkClient.isConnected()) {
            appendTo(getOrCreateConversation(GENERAL_ID, true), "SYSTEM", "Already connected.", false);
            return;
        }
        String host = hostField.getText().trim();
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException ex) {
            appendTo(getOrCreateConversation(GENERAL_ID, true), "ERROR", "Port must be a number.", false);
            return;
        }
        if (port < 1 || port > 65535) {
            appendTo(getOrCreateConversation(GENERAL_ID, true), "ERROR", "Port must be between 1 and 65535.", false);
            return;
        }
        String requestedUsername = userField.getText().trim();
        connectBtn.setText("Connecting");
        connectBtn.setDisable(true);

        networkClient.connect(
                host,
                port,
                requestedUsername,
                () -> {
                    username = requestedUsername;
                    Platform.runLater(() -> {
                        appendTo(getOrCreateConversation(GENERAL_ID, true), "SYSTEM", "Connected as " + username, false);
                        setConnectedUi(true);
                        selectConversation(getOrCreateConversation(GENERAL_ID, true));
                    });
                },
                this::handle,
                error -> Platform.runLater(() -> appendTo(getOrCreateConversation(GENERAL_ID, true), "ERROR", error, false)),
                () -> Platform.runLater(() -> setConnectedUi(false))
        );
    }

    private void send() {
        if (!networkClient.isConnected()) {
            appendTo(getOrCreateConversation(GENERAL_ID, true), "ERROR", "You are not connected.", false);
            return;
        }
        if (activeConversation == null) {
            return;
        }
        String text = inputField.getText().trim();
        if (text.isBlank()) {
            return;
        }
        if ("/help".equalsIgnoreCase(text)) {
            appendTo(activeConversation, "SYSTEM",
                    "Commands: /oracle, /roll, /time, /users, /help. Use Image to send PNG/JPG/GIF (max 10 MB).",
                    false);
            inputField.clear();
            return;
        }
        if (text.startsWith("/")) {
            if (!sendToServer(new Message("COMMAND", username, "SERVER", text, System.currentTimeMillis()))) {
                return;
            }
        } else {
            String to = activeConversation.isGeneral() ? GENERAL_ID : activeConversation.targetId;
            if (!sendToServer(new Message("CHAT", username, to, text, System.currentTimeMillis()))) {
                return;
            }
        }
        inputField.clear();
    }

    private void pickAndSendImage() {
        if (!networkClient.isConnected()) {
            appendTo(getOrCreateConversation(GENERAL_ID, true), "ERROR", "You are not connected.", false);
            return;
        }
        if (activeConversation == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Send image");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                "Images", "*.png", "*.jpg", "*.jpeg", "*.gif"));
        File file = chooser.showOpenDialog(stage);
        if (file == null) {
            return;
        }
        try {
            ImageMessage.Encoded encoded = ImageMessage.encode(file.toPath());
            String to = activeConversation.isGeneral() ? GENERAL_ID : activeConversation.targetId;
            sendToServer(new Message("CHAT", username, to, encoded.wireBody(), System.currentTimeMillis()));
        } catch (IllegalArgumentException | IOException ex) {
            appendTo(activeConversation, "ERROR", "Image send failed: " + ex.getMessage(), false);
        }
    }

    private void clearActiveConversation() {
        if (activeConversation == null) {
            return;
        }
        activeConversation.lines.clear();
        activeConversation.lastPreview = "";
        updateCountLabel();
        refreshConversationList();
    }

    private void handle(Message message) {
        Platform.runLater(() -> {
            switch (message.type()) {
                case "CHAT" -> routeChatMessage(message);
                case "SYSTEM", "ERROR" -> routeSystemMessage(message);
                case "USER_LIST" -> updateUsers(message.body());
                default -> appendTo(getOrCreateConversation(GENERAL_ID, true), "RAW", message.body(), false);
            }
        });
    }

    private void routeChatMessage(Message message) {
        String body = message.body();
        boolean isPrivate = message.privateMessage();
        String displayBody = body == null ? "" : body;
        boolean mine = username != null && username.equalsIgnoreCase(message.from());

        Conversation conversation;
        if (isPrivate) {
            String peer = mine ? message.to() : message.from();
            conversation = getOrCreateConversation(peer, false);
        } else {
            conversation = getOrCreateConversation(GENERAL_ID, true);
        }

        ImageMessage.decode(displayBody).ifPresentOrElse(
                decoded -> appendImage(conversation, message.from(), decoded, mine),
                () -> appendTo(conversation, message.from(), displayBody, mine)
        );
    }

    private void routeSystemMessage(Message message) {
        String text = message.from() + ": " + message.body();
        boolean mine = false;
        Conversation target;
        if ("ALL".equalsIgnoreCase(message.to())) {
            target = getOrCreateConversation(GENERAL_ID, true);
        } else if (username != null && username.equalsIgnoreCase(message.to())) {
            target = activeConversation != null ? activeConversation : getOrCreateConversation(GENERAL_ID, true);
        } else {
            target = getOrCreateConversation(GENERAL_ID, true);
        }
        appendTo(target, message.type(), text, mine);
    }

    private void updateUsers(String csv) {
        onlineUsers.clear();
        if (csv != null && !csv.isBlank()) {
            Arrays.stream(csv.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isBlank())
                    .filter(s -> !s.equalsIgnoreCase(username))
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .map(name -> new UserRow(name, true))
                    .forEach(onlineUsers::add);
        }
        onlineCountLabel.setText(onlineUsers.size() + " online");
        refreshConversationList();
    }

    private void appendImage(Conversation conversation, String author, ImageMessage.Decoded decoded, boolean mine) {
        String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        String caption = "Image: " + decoded.fileName();
        Image image = new Image(new ByteArrayInputStream(decoded.data()));
        if (image.isError()) {
            appendTo(conversation, "ERROR", "Image could not be decoded: " + decoded.fileName(), false);
            return;
        }
        conversation.lines.add(ChatLine.withImage(safeName(author, "Unknown"), caption, mine, time, image));
        trimConversation(conversation);
        conversation.lastPreview = "Image: " + decoded.fileName();
        notifyConversationUpdated(conversation);
    }

    private void appendTo(Conversation conversation, String author, String text, boolean mine) {
        String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        conversation.lines.add(ChatLine.text(safeName(author, "Unknown"), text == null ? "" : text, mine, time));
        trimConversation(conversation);
        conversation.lastPreview = preview(text);
        notifyConversationUpdated(conversation);
    }

    private void trimConversation(Conversation conversation) {
        while (conversation.lines.size() > MAX_CHAT_LINES_PER_CONVERSATION) {
            conversation.lines.remove(0);
        }
    }

    private void notifyConversationUpdated(Conversation conversation) {

        if (conversation != activeConversation) {
            conversation.unread++;
        }
        refreshConversationList();

        if (conversation == activeConversation) {
            updateCountLabel();
            scrollChatToEnd();
        }
    }

    private static String preview(String text) {
        if (text == null) {
            return "";
        }
        if (ImageMessage.isImagePayload(text)) {
            return ImageMessage.previewLabel(text);
        }
        String oneLine = text.replace('\n', ' ').trim();
        return oneLine.length() <= 42 ? oneLine : oneLine.substring(0, 39) + "...";
    }

    private void applyFilter() {
        if (filteredChatLines == null) {
            return;
        }
        String q = searchTerm.get();
        filteredChatLines.setPredicate(line -> q.isBlank()
                || line.author().toLowerCase(Locale.ROOT).contains(q)
                || line.message().toLowerCase(Locale.ROOT).contains(q)
                || line.time().toLowerCase(Locale.ROOT).contains(q)
                || (line.hasImage() && line.message().toLowerCase(Locale.ROOT).contains(q)));
    }

    private void exportChat() {
        if (activeConversation == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export chat to text file");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Text files", "*.txt"));
        String suffix = activeConversation.isGeneral() ? "general" : activeConversation.targetId;
        chooser.setInitialFileName("icq-" + suffix + "-export.txt");
        File file = chooser.showSaveDialog(stage);
        if (file == null) {
            return;
        }
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file, StandardCharsets.UTF_8))) {
            for (ChatLine line : activeConversation.lines) {
                writer.write("[" + line.time() + "] " + line.author() + ": " + line.message());
                writer.newLine();
            }
            appendTo(activeConversation, "SYSTEM", "Chat exported to " + file.getName(), false);
        } catch (IOException ex) {
            appendTo(activeConversation, "ERROR", "Export failed: " + ex.getMessage(), false);
        }
    }

    private void updateComposerPrompt() {
        if (activeConversation == null) {
            inputField.setPromptText("Type a message...");
            return;
        }
        if (activeConversation.isGeneral()) {
            inputField.setPromptText("Message everyone in general chat...");
        } else {
            inputField.setPromptText("Private message to " + activeConversation.targetId + "...");
        }
    }

    private void updateCountLabel() {
        if (activeConversation == null) {
            countLabel.setText("0 messages");
            return;
        }
        countLabel.setText(activeConversation.lines.size() + " messages");
    }

    private void scrollChatToEnd() {
        if (filteredChatLines != null && !filteredChatLines.isEmpty()) {
            chatList.scrollTo(filteredChatLines.size() - 1);
        }
    }

    private void setConnectedUi(boolean connected) {
        if (connected) {
            statusLabel.setText("ONLINE");
            statusLabel.getStyleClass().remove("status-offline");
            if (!statusLabel.getStyleClass().contains("status-online")) {
                statusLabel.getStyleClass().add("status-online");
            }
            connectBtn.setText("Connected");
            connectBtn.setDisable(true);
        } else {
            networkClient.close();
            statusLabel.setText("OFFLINE");
            statusLabel.getStyleClass().remove("status-online");
            if (!statusLabel.getStyleClass().contains("status-offline")) {
                statusLabel.getStyleClass().add("status-offline");
            }
            connectBtn.setText("Connect");
            connectBtn.setDisable(false);
            onlineUsers.clear();
            onlineCountLabel.setText("0 online");
            refreshConversationList();
        }
    }

    private boolean sendToServer(Message message) {
        if (!networkClient.send(message)) {
            appendTo(getOrCreateConversation(GENERAL_ID, true), "ERROR", "Send failed. Disconnected.", false);
            setConnectedUi(false);
            return false;
        }
        return true;
    }

    private void disconnectFromServer() {
        networkClient.disconnect();
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private static String safeName(String value, String fallback) {
        String normalized = normalize(value);
        return normalized.isBlank() ? fallback : normalized;
    }

    private static String conversationKey(String value) {
        return normalize(value).toLowerCase(Locale.ROOT);
    }

    private void animateTitlePulse(Text title) {
        Timeline pulse = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(title.opacityProperty(), 0.85)),
                new KeyFrame(Duration.seconds(1.8), new KeyValue(title.opacityProperty(), 1.0)),
                new KeyFrame(Duration.seconds(3.6), new KeyValue(title.opacityProperty(), 0.85))
        );
        pulse.setCycleCount(Animation.INDEFINITE);
        pulse.play();
    }

}
