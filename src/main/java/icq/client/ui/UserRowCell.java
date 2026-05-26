package icq.client.ui;

import icq.client.UserRow;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Circle;

import java.util.Locale;
import java.util.function.Predicate;

public class UserRowCell extends ListCell<UserRow> {
    private final Predicate<String> hasConversation;

    public UserRowCell(Predicate<String> hasConversation) {
        this.hasConversation = hasConversation;
    }

    @Override
    protected void updateItem(UserRow item, boolean empty) {
        super.updateItem(item, empty);
        if (empty || item == null) {
            setGraphic(null);
            setText(null);
            return;
        }

        StackPane avatar = avatarStack(safeName(item.name(), "?").substring(0, 1).toUpperCase(Locale.ROOT));
        Circle dot = new Circle(4, javafx.scene.paint.Color.web("#ef4444"));
        Label name = new Label(item.name());
        name.getStyleClass().add("user-name");
        Label action = new Label("DM");
        action.getStyleClass().add("user-dm-hint");

        HBox row = new HBox(10, avatar, dot, name);
        HBox.setHgrow(name, Priority.ALWAYS);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("user-row");

        if (hasConversation.test(item.name())) {
            action.getStyleClass().add("user-dm-active");
            row.getChildren().add(action);
        }

        setGraphic(row);
        setText(null);
    }

    private static StackPane avatarStack(String letter) {
        Circle circle = new Circle(18);
        circle.getStyleClass().add("avatar-user");
        Label initial = new Label(letter);
        initial.getStyleClass().add("avatar-letter");
        StackPane stack = new StackPane(circle, initial);
        stack.getStyleClass().add("avatar-stack");
        return stack;
    }

    private static String safeName(String value, String fallback) {
        String normalized = value == null ? "" : value.trim();
        return normalized.isBlank() ? fallback : normalized;
    }
}
