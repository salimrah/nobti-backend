package ma.nobti.provider.application.dto;

import ma.nobti.provider.domain.model.ProviderStatus;

import java.time.Instant;
import java.util.UUID;

public record ProviderResponse(
        UUID id,
        UUID userId,
        String name,
        String description,
        String logoUrl,
        String address,
        Double latitude,
        Double longitude,
        String category,
        ProviderStatus status,
        boolean verified,
        boolean priorityQueueEnabled,
        boolean wheelchairAccessible,
        boolean signLanguage,
        boolean sensoryFriendly,
        String subscriptionTier,
        double averageRating,
        int ratingCount,
        boolean openNow,
        String timeZone,
        /** Null while it is open by its hours, or if it never opens. */
        Instant nextOpening,
        boolean appointmentsEnabled,
        boolean walkInsEnabled,
        /** Only while the provider is rejected, which only the owner can see. */
        String rejectionReason
) {}
