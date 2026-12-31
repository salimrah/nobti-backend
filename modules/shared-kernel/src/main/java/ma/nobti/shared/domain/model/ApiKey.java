package ma.nobti.shared.domain.model;

import jakarta.persistence.*;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "api_keys", indexes = {
        @Index(name = "idx_api_key_hash", columnList = "keyHash", unique = true)
})
@Getter
@NoArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class ApiKey {

    @Id
    @GeneratedValue
    @EqualsAndHashCode.Include
    private UUID id;

    @Column(name = "key_hash", nullable = false, unique = true, length = 64)
    @Setter
    private String keyHash;

    @Column(name = "owner", nullable = false)
    @Setter
    private String owner;

    @Column(name = "permissions", length = 500)
    @Setter
    private String permissions;

    @Column(name = "expires_at")
    @Setter
    private Instant expiresAt;

    @Column(name = "revoked", nullable = false)
    @Setter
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
}
