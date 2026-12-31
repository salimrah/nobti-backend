package ma.nobti.provider.domain.model;

import java.time.ZoneId;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Entity
@Table(name = "provider")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Provider {

    public static final String DEFAULT_TIME_ZONE = "Africa/Casablanca";

    @Id
    @GeneratedValue
    @EqualsAndHashCode.Include
    private UUID id;

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false, length = 200)
    private String name;

    private String description;

    private String logoUrl;

    private String address;

    private Double latitude;

    private Double longitude;

    @Column(length = 50)
    private String category;

    /** Opening hours and bookable times are local times in this zone. */
    @Column(name = "time_zone", nullable = false, length = 50)
    private String timeZone = DEFAULT_TIME_ZONE;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProviderStatus status;

    /** Why Nobti did not approve it. */
    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(nullable = false)
    private boolean verified;

    private Instant verificationDate;

    @Column(name = "priority_queue_enabled", nullable = false)
    private boolean priorityQueueEnabled;

    @Column(name = "wheelchair_accessible", nullable = false)
    private boolean wheelchairAccessible;

    @Column(name = "sign_language", nullable = false)
    private boolean signLanguage;

    @Column(name = "sensory_friendly", nullable = false)
    private boolean sensoryFriendly;

    @OneToMany(mappedBy = "provider", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonIgnore
    private List<ProviderService> services = new ArrayList<>();

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    public Provider(UUID userId, String name, String category) {
        this.userId = userId;
        this.name = name;
        this.category = category;
        this.status = ProviderStatus.PENDING;
        this.verified = false;
        this.priorityQueueEnabled = false;
        this.wheelchairAccessible = false;
        this.signLanguage = false;
        this.sensoryFriendly = false;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public static Provider create(UUID userId, String name, String category) {
        return new Provider(userId, name, category);
    }

    public void addService(String serviceName, Duration duration, BigDecimal price, String category) {
        this.services.add(new ProviderService(this, serviceName, duration, price, category));
        this.updatedAt = Instant.now();
    }

    /** Stops offering it. The service itself stays, because appointments and payments refer to it. */
    public void removeService(UUID serviceId) {
        findService(serviceId).ifPresent(ProviderService::deactivate);
        this.updatedAt = Instant.now();
    }

    public void updateInfo(String name, String description, String logoUrl, String address, String category) {
        if (name != null) this.name = name;
        if (description != null) this.description = description;
        if (logoUrl != null) this.logoUrl = logoUrl;
        if (address != null) this.address = address;
        if (category != null) this.category = category;
        this.updatedAt = Instant.now();
    }

    public void moveTo(Double latitude, Double longitude) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.updatedAt = Instant.now();
    }

    public void changeTimeZone(String timeZone) {
        // Only named zones: an offset such as +01:00 would ignore changes of the clock.
        if (!ZoneId.getAvailableZoneIds().contains(timeZone)) {
            throw new IllegalArgumentException("Unknown time zone: " + timeZone);
        }
        this.timeZone = timeZone;
        this.updatedAt = Instant.now();
    }

    public boolean isActive() {
        return this.status == ProviderStatus.ACTIVE;
    }

    public Optional<ProviderService> findService(UUID serviceId) {
        return this.services.stream()
                .filter(s -> s.getId().equals(serviceId))
                .findFirst();
    }

    public List<ProviderService> getActiveServices() {
        return this.services.stream()
                .filter(ProviderService::isActive)
                .toList();
    }

    public void approve() {
        this.status = ProviderStatus.ACTIVE;
        this.rejectionReason = null;
        this.verified = true;
        this.verificationDate = Instant.now();
    }

    /** @param reason what the owner should correct; may be empty */
    public void reject(String reason) {
        this.status = ProviderStatus.REJECTED;
        this.rejectionReason = reason == null || reason.isBlank() ? null : reason.strip();
    }

    /** The owner corrected the details and asks for another look. */
    public void applyAgain() {
        if (status != ProviderStatus.REJECTED) {
            throw new IllegalStateException("Only a rejected provider can apply again");
        }
        this.status = ProviderStatus.PENDING;
        this.rejectionReason = null;
    }

    public void suspend() {
        this.status = ProviderStatus.INACTIVE;
    }

    /** Unlike an approval, this does not verify the business. */
    public void reactivate() {
        this.status = ProviderStatus.ACTIVE;
    }

    public void allowPriorities(boolean allowed) {
        this.priorityQueueEnabled = allowed;
    }

    public void updateAccessibility(boolean wheelchairAccessible, boolean signLanguage, boolean sensoryFriendly) {
        this.wheelchairAccessible = wheelchairAccessible;
        this.signLanguage = signLanguage;
        this.sensoryFriendly = sensoryFriendly;
        this.updatedAt = Instant.now();
    }
}
