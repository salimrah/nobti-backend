package ma.nobti.shared.domain.model;

import java.util.Locale;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "api_keys", indexes = {
        @Index(name = "idx_api_key_hash", columnList = "keyHash", unique = true)
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class ApiKey {

    @Id
    @GeneratedValue
    @EqualsAndHashCode.Include
    private UUID id;

    @Column(name = "key_hash", nullable = false, unique = true, length = 64)
    private String keyHash;

    @Column(name = "owner", nullable = false)
    private String owner;

    @Column(name = "permissions", length = 500)
    private String permissions;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "revoked", nullable = false)
    private boolean revoked;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    /** @param permissions empty for reading only */
    public static ApiKey issue(String keyHash, String owner, String permissions, Instant expiresAt) {
        ApiKey key = new ApiKey();
        key.keyHash = keyHash;
        key.owner = owner;
        key.permissions = permissions == null || permissions.isBlank()
                ? "read" : permissions.trim().toLowerCase(Locale.ROOT);
        key.expiresAt = expiresAt;
        return key;
    }

    public void revoke() {
        if (revoked) {
            throw new IllegalArgumentException("This API key is already revoked");
        }
        this.revoked = true;
    }
}
