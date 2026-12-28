package ma.nobti.admin.application.dto;

import java.util.UUID;

public record BulkActionResult(UUID userId, boolean success, String error) {
}
