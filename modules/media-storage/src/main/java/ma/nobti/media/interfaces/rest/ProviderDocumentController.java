package ma.nobti.media.interfaces.rest;

import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import lombok.RequiredArgsConstructor;
import ma.nobti.media.domain.port.StoragePort;
import ma.nobti.payment.domain.port.ProviderLookupPort;
import ma.nobti.shared.domain.port.ProviderDocumentPort;
import ma.nobti.shared.domain.user.UserPrincipal;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/** A provider uploads verification documents; owners and admins can read them. */
@RestController
@RequestMapping("/api/v1/providers")
@RequiredArgsConstructor
public class ProviderDocumentController {

    private static final Pattern OBJECT_KEY = Pattern.compile(
            "^documents/\\d{4}/\\d{2}/[0-9a-fA-F-]{36}\\.[a-z0-9]{2,5}$");

    private final ProviderDocumentPort documents;
    private final ProviderLookupPort providerLookup;
    private final StoragePort storage;

    /** The content type and size are accepted for older apps, but read from the stored file instead. */
    public record SubmitDocumentRequest(String type, String objectKey, String fileName,
                                        String contentType, long sizeBytes) {
    }

    @GetMapping("/self/documents")
    public ResponseEntity<List<ProviderDocumentPort.DocumentRow>> mine(
            @AuthenticationPrincipal(expression = "id") UUID userId) {
        return ResponseEntity.ok(documents.list(providerId(userId)));
    }

    @PostMapping("/self/documents")
    public ResponseEntity<ProviderDocumentPort.DocumentRow> submit(
            @AuthenticationPrincipal(expression = "id") UUID userId,
            @RequestBody SubmitDocumentRequest request) {
        if (request.objectKey() == null || !OBJECT_KEY.matcher(request.objectKey()).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Upload the file through /storage/uploads?kind=documents first");
        }
        if (documents.list(providerId(userId)).size() >= 10) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Too many documents");
        }
        // Otherwise anyone who learns the key of a document could submit it as their own, and then read it.
        if (documents.isFileInUse(request.objectKey())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This file has already been submitted");
        }
        StoragePort.StoredContent file = storage.load(request.objectKey())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "The file was not uploaded"));
        return ResponseEntity.status(HttpStatus.CREATED).body(documents.submit(
                providerId(userId), request.type(), request.objectKey(), request.fileName(),
                file.contentType(), file.content().length));
    }

    @DeleteMapping("/self/documents/{documentId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal(expression = "id") UUID userId,
                                       @PathVariable UUID documentId) {
        ProviderDocumentPort.DocumentRow document = documents.find(documentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));
        if (!document.providerId().equals(providerId(userId)) || !"PENDING".equals(document.status())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only pending documents can be deleted");
        }
        String objectKey = documents.file(documentId).map(ProviderDocumentPort.DocumentFile::objectKey).orElse(null);
        documents.delete(documentId);
        if (objectKey != null && !documents.isFileInUse(objectKey)) {
            storage.delete(objectKey);
        }
        return ResponseEntity.noContent().build();
    }

    /** Owner or administrator can read the stored file. */
    @GetMapping("/documents/{documentId}/file")
    public ResponseEntity<byte[]> file(@AuthenticationPrincipal UserPrincipal principal,
                                       @PathVariable UUID documentId) {
        ProviderDocumentPort.DocumentRow document = documents.find(documentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));
        boolean owner = false;
        try {
            owner = document.providerId().equals(providerId(principal.id()));
        } catch (ResponseStatusException ignored) {
            // Not a provider — only admins may continue.
        }
        if (!owner && !principal.isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not allowed");
        }
        ProviderDocumentPort.DocumentFile file = documents.file(documentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));
        return storage.load(file.objectKey())
                .map(content -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(content.contentType()))
                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                ContentDisposition.attachment()
                                        .filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
                        .body(content.content()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "File not found"));
    }

    private UUID providerId(UUID userId) {
        return providerLookup.findProviderIdByUserId(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No provider profile found"));
    }
}
