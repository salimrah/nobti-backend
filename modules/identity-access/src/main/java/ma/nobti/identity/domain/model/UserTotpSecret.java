package ma.nobti.identity.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import ma.nobti.shared.domain.crypto.AesGcmStringAttributeConverter;

import java.time.Instant;
import java.util.UUID;

/** TOTP second factor for an account (secret encrypted at rest). */
@Entity
@Table(name = "user_totp_secret")
@Getter
@NoArgsConstructor
public class UserTotpSecret {

    @Id
    @Column(name = "user_id")
    @Setter
    private UUID userId;

    @Column(nullable = false, length = 255)
    @Convert(converter = AesGcmStringAttributeConverter.class)
    @Setter
    private String secret;

    @Column(nullable = false)
    @Setter
    private boolean enabled;

    @Column(name = "confirmed_at")
    @Setter
    private Instant confirmedAt;

    /** Highest time step already accepted, so a code cannot be replayed. */
    @Column(name = "last_used_step")
    @Setter
    private Long lastUsedStep;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void prePersist() {
        if (createdAt == null) createdAt = Instant.now();
        updatedAt = Instant.now();
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }
}
