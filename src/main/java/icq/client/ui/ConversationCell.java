package icq.client.ui;

import icq.client.Conversation;
import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;

import java.util.function.Supplier;

public class ConversationCell extends ListCell<Conversation> {
    private final ListView<Conversation> conversationList;
    private final Supplier<Conversation> activeConversation;

    public ConversationCell(ListView<Conversation> conversationList, Supplier<Conversation> activeConversation) {
        this.conversationList = conversationList;
        this.activeConversation = activeConversation;
    }

    @Override
    protected void updateItem(Conversation item, boolean empty) {
        super.updateItem(item, empty);
        if (empty || item == null) {
            setGraphic(null);
            setText(null);
            return;
        }

        StackPane avatar = avatarStack(item.iconLetter(), item.general);
        Label title = new Label(item.title());
        title.getStyleClass().add("conversation-title");
        String previewText = item.lastPreview.isBlank()
                ? (item.general ? "Broadcast messages" : "No messages yet")
                : item.lastPreview;
        Label preview = new Label(previewText);
        preview.getStyleClass().add("conversation-preview");
        preview.setWrapText(false);
        double badgeSpace = item.unread > 0 ? 45 : 0;
        preview.maxWidthProperty().bind(Bindings.createDoubleBinding(
                () -> Math.max(60, conversationList.getWidth() - 88 - badgeSpace),
                conversationList.widthProperty()
        ));

        VBox textCol = new VBox(2, title, preview);
        textCol.setMinWidth(0);
        HBox.setHgrow(textCol, Priority.ALWAYS);

        HBox row = new HBox(10, avatar, textCol);
        row.setAlignment(Pos.CENTER_LEFT);

        if (item.unread > 0) {
            Label badge = new Label(String.valueOf(item.unread));
            badge.getStyleClass().add("unread-badge");
            row.getChildren().add(badge);
        }

        row.getStyleClass().setAll("conversation-row");
        if (item == activeConversation.get()) {
            row.getStyleClass().add("conversation-row-selected");
        }

        setGraphic(row);
        setText(null);
    }

    private static StackPane avatarStack(String letter, boolean general) {
        Circle circle = new Circle(18);
        circle.getStyleClass().add(general ? "avatar-general" : "avatar-user");
        Label initial = new Label(letter);
        initial.getStyleClass().add("avatar-letter");
        StackPane stack = new StackPane(circle, initial);
        stack.getStyleClass().add("avatar-stack");
        return stack;
    }
}
