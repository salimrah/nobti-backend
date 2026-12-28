package ma.nobti.provider.application.dto;

import ma.nobti.provider.domain.model.ProviderStatus;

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
        String timeZone
) {}
