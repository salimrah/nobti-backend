package ma.nobti.admin.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.admin.application.dto.AdminApiKeyView;
import ma.nobti.admin.application.dto.CreateApiKeyRequest;
import ma.nobti.admin.application.dto.CreatedApiKeyResponse;
import ma.nobti.shared.domain.Brand;
import ma.nobti.shared.domain.model.ApiKey;
import ma.nobti.shared.domain.port.ApiKeyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/** API keys for other systems. */
@Service
@RequiredArgsConstructor
public class AdminApiKeyService {

    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();

    private final AdminAuditService auditService;
    private final ApiKeyRepository apiKeys;
    private final Brand brand;
    private final AdminActors actors;

    @Transactional(readOnly = true)
    public List<AdminApiKeyView> listApiKeys() {
        return apiKeys.findAllByOrderByCreatedAtDesc().stream()
                .map(AdminApiKeyService::toApiKeyView).toList();
    }

    @Transactional
    public CreatedApiKeyResponse createApiKey(UUID actorId, String actorLabel, CreateApiKeyRequest request) {
        String owner = request.owner() == null ? "" : request.owner().trim();
        if (owner.isEmpty()) {
            throw new IllegalArgumentException("Owner is required");
        }
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String plaintext = brand.codePrefix().toLowerCase(java.util.Locale.ROOT) + "_"
                + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        ApiKey key = new ApiKey();
        key.setKeyHash(org.apache.commons.codec.digest.DigestUtils.sha256Hex(plaintext));
        key.setOwner(owner);
        key.setPermissions(request.permissions() == null || request.permissions().isBlank()
                ? "read" : request.permissions().trim().toLowerCase(java.util.Locale.ROOT));
        key.setExpiresAt(request.expiresAt());
        apiKeys.save(key);
        auditService.record(actorId, actors.nameOf(actorId, actorLabel), "API_KEY_CREATED", "API_KEY",
                key.getId(), Map.of("owner", owner, "permissions", key.getPermissions()));
        return new CreatedApiKeyResponse(key.getId(), key.getOwner(), plaintext,
                key.getPermissions(), key.getExpiresAt());
    }

    @Transactional
    public void revokeApiKey(UUID actorId, String actorLabel, UUID keyId) {
        ApiKey key = apiKeys.findById(keyId)
                .orElseThrow(() -> new NoSuchElementException("API key not found"));
        if (key.isRevoked()) {
            throw new IllegalArgumentException("This API key is already revoked");
        }
        key.setRevoked(true);
        apiKeys.save(key);
        auditService.record(actorId, actors.nameOf(actorId, actorLabel), "API_KEY_REVOKED", "API_KEY",
                keyId, Map.of("owner", key.getOwner()));
    }

    private static AdminApiKeyView toApiKeyView(ApiKey key) {
        return new AdminApiKeyView(key.getId(), key.getOwner(), key.getPermissions(),
                key.getExpiresAt(), key.isRevoked(), key.getCreatedAt());
    }
}
