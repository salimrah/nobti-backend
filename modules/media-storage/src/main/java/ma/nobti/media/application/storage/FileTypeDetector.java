package ma.nobti.media.application.storage;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;

/** Recognizes the accepted file types by their first bytes. What the client says about a file proves nothing. */
public final class FileTypeDetector {

    private static final Set<String> HEIC_BRANDS = Set.of("heic", "heix", "heim", "heis", "hevc", "hevx", "mif1", "msf1");

    public enum FileType {
        JPEG("image/jpeg", "jpg"),
        PNG("image/png", "png"),
        GIF("image/gif", "gif"),
        WEBP("image/webp", "webp"),
        HEIC("image/heic", "heic"),
        PDF("application/pdf", "pdf");

        private final String contentType;
        private final String extension;

        FileType(String contentType, String extension) {
            this.contentType = contentType;
            this.extension = extension;
        }

        public String contentType() {
            return contentType;
        }

        public String extension() {
            return extension;
        }
    }

    private FileTypeDetector() {
    }

    public static Optional<FileType> detect(byte[] content) {
        String start = new String(content, 0, Math.min(content.length, 12), StandardCharsets.ISO_8859_1);
        if (start.startsWith("\u00ff\u00d8\u00ff")) {
            return Optional.of(FileType.JPEG);
        }
        if (start.startsWith("\u0089PNG\r\n\u001a\n")) {
            return Optional.of(FileType.PNG);
        }
        if (start.startsWith("GIF87a") || start.startsWith("GIF89a")) {
            return Optional.of(FileType.GIF);
        }
        if (start.startsWith("%PDF-")) {
            return Optional.of(FileType.PDF);
        }
        if (start.length() == 12 && start.startsWith("RIFF") && start.endsWith("WEBP")) {
            return Optional.of(FileType.WEBP);
        }
        if (start.length() == 12 && start.startsWith("ftyp", 4) && HEIC_BRANDS.contains(start.substring(8))) {
            return Optional.of(FileType.HEIC);
        }
        return Optional.empty();
    }
}
