package ma.nobti.subscription.application.dto;

import ma.nobti.subscription.domain.model.SubscriptionTier;

public record UpdateSubscriptionRequest(
        SubscriptionTier tier,
        String stripeSubscriptionId
) {}
