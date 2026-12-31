package ma.nobti.identity.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ma.nobti.shared.domain.crypto.AesGcmStringAttributeConverter;

import java.time.Instant;
import java.util.UUID;

/** TOTP second factor for an account (secret encrypted at rest). */
@Entity
@Table(name = "user_totp_secret")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserTotpSecret {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(nullable = false, length = 255)
    @Convert(converter = AesGcmStringAttributeConverter.class)
    private String secret;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    /** Highest time step already accepted, so a code cannot be replayed. */
    @Column(name = "last_used_step")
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

    public UserTotpSecret(UUID userId) {
        this.userId = userId;
    }

    /** Starts over with a new secret, which only counts once it is confirmed. */
    public void startSetup(String newSecret) {
        if (enabled) {
            throw new IllegalArgumentException("Two-factor authentication is already enabled");
        }
        this.secret = newSecret;
        this.confirmedAt = null;
        this.lastUsedStep = null;
    }

    /** @param step the time step of the first correct code */
    public void confirm(long step) {
        this.enabled = true;
        this.confirmedAt = Instant.now();
        this.lastUsedStep = step;
    }

    /**
     * Uses up the time step of a correct code.
     *
     * @return false if this code, or a later one, was used before
     */
    public boolean use(long step) {
        if (lastUsedStep != null && step <= lastUsedStep) {
            return false;
        }
        this.lastUsedStep = step;
        return true;
    }
}
