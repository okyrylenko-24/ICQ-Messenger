package icq.client;

import javafx.scene.image.Image;

public record ChatLine(String author, String message, boolean mine, String time, Image image) {
    public static ChatLine text(String author, String message, boolean mine, String time) {
        return new ChatLine(author, message, mine, time, null);
    }

    public static ChatLine withImage(String author, String message, boolean mine, String time, Image image) {
        return new ChatLine(author, message, mine, time, image);
    }

    public boolean hasImage() {
        return image != null;
    }
}
