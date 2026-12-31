package ma.nobti.notification.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** One row per channel attempt for a notification. */
@Entity
@Table(name = "notification_delivery")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationDelivery {

    @Id
    private UUID id;

    @Column(name = "notification_id", nullable = false)
    private UUID notificationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private NotificationChannel channel;

    @Column(length = 32)
    private String provider;

    @Column(name = "recipient_masked", length = 120)
    private String recipientMasked;

    @Column(name = "recipient_hash", length = 64)
    private String recipientHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private DeliveryStatus status;

    @Column(nullable = false)
    private int attempt;

    @Column(name = "provider_message_id", length = 160)
    private String providerMessageId;

    @Column(name = "error_code", length = 64)
    private String errorCode;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    @Column(name = "latency_ms")
    private Integer latencyMs;

    @Column(name = "queued_at")
    private Instant queuedAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "opened_at")
    private Instant openedAt;

    @Column(name = "clicked_at")
    private Instant clickedAt;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist
    void prePersist() {
        if (id == null) id = UUID.randomUUID();
        if (createdAt == null) createdAt = Instant.now();
        if (status == null) status = DeliveryStatus.QUEUED;
    }

    public static NotificationDelivery inApp(UUID notificationId) {
        NotificationDelivery d = new NotificationDelivery();
        d.notificationId = notificationId;
        d.channel = NotificationChannel.IN_APP;
        d.provider = "in-app";
        d.status = DeliveryStatus.SENT;
        d.attempt = 1;
        d.queuedAt = Instant.now();
        d.sentAt = Instant.now();
        return d;
    }

    public static NotificationDelivery queued(UUID notificationId, NotificationChannel channel,
                                              String provider, String recipientMasked) {
        NotificationDelivery d = new NotificationDelivery();
        d.notificationId = notificationId;
        d.channel = channel;
        d.provider = provider;
        d.recipientMasked = recipientMasked;
        d.status = DeliveryStatus.QUEUED;
        d.queuedAt = Instant.now();
        d.nextAttemptAt = Instant.now();
        d.attempt = 0;
        return d;
    }

    /** @param retryAt when to try again if no result is ever recorded */
    public void markSending(Instant retryAt) {
        this.status = DeliveryStatus.SENDING;
        this.nextAttemptAt = retryAt;
        this.attempt += 1;
    }

    public void markSent(String providerMessageId, Integer latencyMs) {
        this.status = DeliveryStatus.SENT;
        this.providerMessageId = providerMessageId;
        this.latencyMs = latencyMs;
        this.sentAt = Instant.now();
        this.nextAttemptAt = null;
        this.errorCode = null;
        this.errorMessage = null;
    }

    /** Schedules a retry; pass {@code null} as nextAttemptAt to make the failure terminal. */
    public void markFailed(String errorCode, String errorMessage, Instant nextAttemptAt) {
        this.status = DeliveryStatus.FAILED;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage == null ? null : errorMessage.substring(0, Math.min(2000, errorMessage.length()));
        this.nextAttemptAt = nextAttemptAt;
    }

    public void markSuppressed(String errorCode, String errorMessage) {
        this.status = DeliveryStatus.SUPPRESSED;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.nextAttemptAt = null;
    }

    /** @param when null for now */
    public void markDelivered(Instant when) {
        this.status = DeliveryStatus.DELIVERED;
        this.deliveredAt = when == null ? Instant.now() : when;
    }

    /** The company that sends the message confirmed it, at the given time (null for now). */
    public void confirmSent(Instant when) {
        markSent(providerMessageId, latencyMs);
        if (when != null) {
            this.sentAt = when;
        }
    }

    /** The id that the company which sends the message uses for it. */
    public void identify(String providerMessageId) {
        if (providerMessageId != null && !providerMessageId.isBlank()) {
            this.providerMessageId = providerMessageId;
        }
    }

    /** Waits, for example until the quiet hours of the user are over. */
    public void deferUntil(Instant when) {
        this.nextAttemptAt = when;
    }

    public void retry() {
        if (status != DeliveryStatus.FAILED) {
            throw new IllegalArgumentException("Only failed deliveries can be retried");
        }
        queueAgain();
    }

    /** Also for a message that was sent but got lost. */
    public void resend() {
        if (status == DeliveryStatus.QUEUED || status == DeliveryStatus.SENDING) {
            throw new IllegalArgumentException("This delivery is already queued");
        }
        queueAgain();
    }

    private void queueAgain() {
        this.status = DeliveryStatus.QUEUED;
        this.nextAttemptAt = Instant.now();
        this.errorCode = null;
        this.errorMessage = null;
    }

    public boolean arrived() {
        return status == DeliveryStatus.SENT || status == DeliveryStatus.DELIVERED;
    }

    public boolean terminal() {
        return status == DeliveryStatus.SENT
                || status == DeliveryStatus.DELIVERED
                || status == DeliveryStatus.SUPPRESSED
                || (status == DeliveryStatus.FAILED && nextAttemptAt == null);
    }
}
