package ma.nobti.media.interfaces.rest;

import ma.nobti.media.application.storage.FileTypeDetector;
import lombok.RequiredArgsConstructor;
import ma.nobti.media.domain.port.StoragePort;
import ma.nobti.media.application.storage.StorageProperties;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Upload endpoint shared by the mobile app (avatars, portfolio, reviews, documents). Documents are private and
 * can only be read through {@link ProviderDocumentController}, which checks who is asking.
 */
@RestController
@RequestMapping("/api/v1/storage")
@RequiredArgsConstructor
public class StorageController {

    private static final Set<String> KINDS = Set.of(
            "avatars", "portfolio", "reviews", "documents", "general");

    private final StoragePort storage;
    private final StorageProperties props;

    /** {@code url} is null for documents. */
    public record UploadResponse(String key, String url, String contentType, long size) {
    }

    @PostMapping(value = "/uploads", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadResponse> upload(@RequestParam("file") MultipartFile file,
                                                 @RequestParam(defaultValue = "general") String kind) throws IOException {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("The uploaded file is empty");
        }
        if (file.getSize() > props.getMaxUploadBytes()) {
            throw new IllegalArgumentException("File too large (max " + props.getMaxUploadBytes() + " bytes)");
        }
        byte[] content = file.getBytes();
        FileTypeDetector.FileType type = FileTypeDetector.detect(content)
                .orElseThrow(() -> new IllegalArgumentException("Unsupported file type. Send an image or a PDF."));
        String normalizedKind = kind.trim().toLowerCase(Locale.ROOT);
        if (!KINDS.contains(normalizedKind)) {
            throw new IllegalArgumentException("Unsupported upload kind: " + kind);
        }
        String month = DateTimeFormatter.ofPattern("yyyy/MM").withZone(ZoneOffset.UTC).format(Instant.now());
        String objectKey = normalizedKind + "/" + month + "/" + UUID.randomUUID() + "." + type.extension();
        StoragePort.Visibility visibility = "documents".equals(normalizedKind)
                ? StoragePort.Visibility.PRIVATE
                : StoragePort.Visibility.PUBLIC;

        StoragePort.StoredObject stored = storage.store(objectKey, content, type.contentType(), visibility);
        return ResponseEntity.ok(new UploadResponse(stored.key(), stored.url(), type.contentType(), content.length));
    }
}
