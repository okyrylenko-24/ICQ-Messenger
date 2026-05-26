package icq.client;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.util.Locale;

public class Conversation {
    public final String targetId;
    public final boolean general;
    public final ObservableList<ChatLine> lines = FXCollections.observableArrayList();
    public int unread;
    public String lastPreview = "";

    public Conversation(String targetId, boolean general) {
        this.targetId = targetId;
        this.general = general;
    }

    public boolean isGeneral() {
        return general;
    }

    public String title() {
        return general ? "General chat" : targetId;
    }

    public String subtitle() {
        if (general) {
            return "Public channel · everyone";
        }
        return "Private · direct message";
    }

    public String iconLetter() {
        return general ? "#" : safeName(targetId, "?").substring(0, 1).toUpperCase(Locale.ROOT);
    }

    private static String safeName(String value, String fallback) {
        String normalized = value == null ? "" : value.trim();
        return normalized.isBlank() ? fallback : normalized;
    }
}
