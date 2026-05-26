package icq.client.ui;

import icq.client.ChatLine;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

public class ChatBubbleCell extends ListCell<ChatLine> {
    private final Label author = new Label();
    private final Label body = new Label();
    private final Label caption = new Label();
    private final ImageView imageView = new ImageView();
    private final VBox bubble = new VBox(4);
    private final HBox row = new HBox();
    private Boolean lastWasImage = null;

    public ChatBubbleCell() {
        author.getStyleClass().add("bubble-author");
        body.setWrapText(true);
        body.getStyleClass().add("bubble-body");
        caption.getStyleClass().add("bubble-body");
        imageView.setFitWidth(300);
        imageView.setPreserveRatio(true);
        imageView.getStyleClass().add("chat-image");
        bubble.setMaxWidth(520);
        bubble.setPadding(new Insets(8, 12, 8, 12));
        row.setPadding(new Insets(4, 10, 4, 10));
        row.getChildren().add(bubble);
    }

    @Override
    protected void updateItem(ChatLine item, boolean empty) {
        super.updateItem(item, empty);
        if (empty || item == null) {
            setText(null);
            setGraphic(null);
            lastWasImage = null;
            return;
        }

        author.setText(item.author() + "  " + item.time());

        boolean isImage = item.hasImage();
        if (lastWasImage == null || lastWasImage != isImage) {
            bubble.getChildren().clear();
            if (isImage) {
                bubble.getChildren().addAll(author, imageView, caption);
            } else {
                bubble.getChildren().addAll(author, body);
            }
            lastWasImage = isImage;
        }

        if (isImage) {
            imageView.setImage(item.image());
            caption.setText(item.message());
        } else {
            body.setText(item.message());
        }

        bubble.getStyleClass().setAll(item.mine() ? "bubble-mine" : "bubble-other");
        row.setAlignment(item.mine() ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        setGraphic(row);
    }
}
