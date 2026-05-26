package icq.common;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public final class ImageMessage {
    public static final String PREFIX = "[image]";
    public static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final Set<String> ALLOWED_EXT = Set.of("png", "jpg", "jpeg", "gif");

    private ImageMessage() {
    }

    public record Encoded(String wireBody, String fileName, String mimeType) {
    }

    public record Decoded(String fileName, String mimeType, byte[] data) {
    }

    public static Encoded encode(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("Not a file: " + file);
        }
        long size = Files.size(file);
        if (size > MAX_BYTES) {
            throw new IllegalArgumentException("Image too large (max 10 MB).");
        }
        String fileName = safeFileName(file.getFileName().toString());
        String mimeType = mimeTypeFor(fileName);
        byte[] bytes = Files.readAllBytes(file);
        if (mismatchesMime(bytes, mimeType)) {
            throw new IllegalArgumentException("File contents do not match a supported image type.");
        }
        String wireBody = PREFIX + mimeType + "|" + fileName + "|" + Base64.getEncoder().encodeToString(bytes);
        return new Encoded(wireBody, fileName, mimeType);
    }

    public static boolean isImagePayload(String body) {
        if (body == null) {
            return false;
        }
        String trimmed = body.trim();
        return trimmed.startsWith(PREFIX);
    }

    public static Optional<Decoded> decode(String body) {
        if (!isImagePayload(body)) {
            return Optional.empty();
        }
        String rest = body.trim().substring(PREFIX.length());
        int first = rest.indexOf('|');
        int second = rest.indexOf('|', first + 1);
        if (first < 0 || second < 0) {
            return Optional.empty();
        }
        String mimeType = rest.substring(0, first);
        String fileName = safeFileName(rest.substring(first + 1, second));
        String base64 = rest.substring(second + 1);
        try {
            byte[] data = Base64.getDecoder().decode(base64);
            if (data.length > MAX_BYTES || !isAllowedMime(mimeType) || mismatchesMime(data, mimeType)) {
                return Optional.empty();
            }
            return Optional.of(new Decoded(fileName, mimeType, data));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public static String previewLabel(String body) {
        return imageFileName(body)
                .map(name -> "Image: " + name)
                .orElse("Image");
    }

    private static String mimeTypeFor(String fileName) {
        String ext = "";
        int dot = fileName.lastIndexOf('.');
        if (dot >= 0 && dot < fileName.length() - 1) {
            ext = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        }
        if (!ALLOWED_EXT.contains(ext)) {
            throw new IllegalArgumentException("Unsupported image type. Use PNG, JPG, or GIF.");
        }
        return switch (ext) {
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "gif" -> "image/gif";
            default -> throw new IllegalArgumentException("Unsupported image type. Use PNG, JPG, or GIF.");
        };
    }

    private static String safeFileName(String fileName) {
        String clean = fileName == null ? "image" : fileName.replace('|', '_').trim();
        return clean.isBlank() ? "image" : clean;
    }

    private static Optional<String> imageFileName(String body) {
        if (!isImagePayload(body)) {
            return Optional.empty();
        }
        String rest = body.trim().substring(PREFIX.length());
        int first = rest.indexOf('|');
        int second = rest.indexOf('|', first + 1);
        if (first < 0 || second < 0) {
            return Optional.empty();
        }
        return Optional.of(safeFileName(rest.substring(first + 1, second)));
    }

    private static boolean isAllowedMime(String mimeType) {
        return "image/png".equals(mimeType)
                || "image/jpeg".equals(mimeType)
                || "image/gif".equals(mimeType);
    }

    private static boolean mismatchesMime(byte[] data, String mimeType) {
        if (data == null || data.length < 4) {
            return true;
        }
        boolean matches = switch (mimeType) {
            case "image/png" -> data.length >= 8
                    && (data[0] & 0xff) == 0x89
                    && data[1] == 0x50
                    && data[2] == 0x4e
                    && data[3] == 0x47
                    && data[4] == 0x0d
                    && data[5] == 0x0a
                    && data[6] == 0x1a
                    && data[7] == 0x0a;
            case "image/jpeg" -> (data[0] & 0xff) == 0xff && (data[1] & 0xff) == 0xd8;
            case "image/gif" -> data.length >= 6
                    && data[0] == 0x47
                    && data[1] == 0x49
                    && data[2] == 0x46
                    && data[3] == 0x38
                    && (data[4] == 0x37 || data[4] == 0x39)
                    && data[5] == 0x61;
            default -> false;
        };
        return !matches;
    }
}
