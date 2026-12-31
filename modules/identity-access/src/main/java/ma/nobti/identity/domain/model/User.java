package ma.nobti.identity.domain.model;

import org.hibernate.annotations.DynamicUpdate;
import jakarta.persistence.*;
import lombok.*;
import ma.nobti.shared.domain.crypto.AesGcmStringAttributeConverter;
import ma.nobti.shared.domain.model.OnboardingStatus;
import ma.nobti.shared.domain.model.UserStatus;

import java.time.Instant;
import java.util.UUID;

/* Writes only changed columns, so that saving an older copy cannot undo a suspension. */
@DynamicUpdate
@Entity @Table(name = "users", indexes = {
        @Index(name = "uq_users_primary_email_hash", columnList = "primary_email_hash", unique = true),
        @Index(name = "uq_users_primary_phone_hash", columnList = "primary_phone_hash", unique = true)
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class User {

    @Id
    @EqualsAndHashCode.Include
    private UUID id;

    @Column(name = "primary_email")
    @Convert(converter = AesGcmStringAttributeConverter.class)
    private String email;

    @Column(name = "primary_email_hash")
    private String emailHash;

    @Column(name = "primary_phone")
    @Convert(converter = AesGcmStringAttributeConverter.class)
    private String phone;

    @Column(name = "primary_phone_hash")
    private String phoneHash;

    @Enumerated(EnumType.STRING)
    private UserStatus status;

    @Column(name = "primary_email_verified")
    private boolean emailVerified;

    @Column(name = "primary_phone_verified")
    private boolean phoneVerified;

    private String timezone;
    private Instant lastLoginAt;
    @Builder.Default private int failedLoginAttempts = 0;
    private Instant lockedUntil;
    private Instant lastFailedLoginAt;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant deletedAt;
    /** When the personal data of a deleted account was erased. */
    private Instant purgedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "onboarding_status")
    private OnboardingStatus onboardingStatus;

    @PrePersist void prePersist(){
        if (id == null) id = UUID.randomUUID();
        createdAt = Instant.now();
        updatedAt = createdAt;
        if (status == null) status = UserStatus.ACTIVE;
        if (timezone == null) timezone = "UTC";
        if (onboardingStatus == null) onboardingStatus = OnboardingStatus.NEW;
    }

    @PreUpdate void preUpdate(){ updatedAt = Instant.now(); }

    public boolean isActive(){ return status == UserStatus.ACTIVE; }

    /** Someone has shown that the email address is theirs. */
    public void confirmEmail() {
        this.emailVerified = true;
    }

    public void confirmPhone() {
        this.phoneVerified = true;
    }

    public void completeOnboarding() {
        this.onboardingStatus = OnboardingStatus.COMPLETED;
    }

    public void suspend() {
        requireNotDeleted();
        this.status = UserStatus.DISABLED;
    }

    /** Lifting a suspension does not skip the verification that was still open before it. */
    public void activate() {
        requireNotDeleted();
        boolean stillUnproven = status == UserStatus.DISABLED && !emailVerified && !phoneVerified;
        this.status = stillUnproven ? UserStatus.PENDING : UserStatus.ACTIVE;
    }

    /** Logins look accounts up by the hashes. Clearing them also lets the person sign up again. */
    public void delete() {
        this.status = UserStatus.DELETED;
        this.deletedAt = Instant.now();
        this.emailHash = null;
        this.phoneHash = null;
    }

    private void requireNotDeleted() {
        if (status == UserStatus.DELETED) {
            throw new IllegalStateException("A deleted account cannot be changed");
        }
    }
}
