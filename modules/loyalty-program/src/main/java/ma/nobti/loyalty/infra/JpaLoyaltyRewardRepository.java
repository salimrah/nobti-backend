package ma.nobti.loyalty.infra;

import ma.nobti.loyalty.domain.model.LoyaltyReward;
import ma.nobti.loyalty.domain.port.LoyaltyRewardRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface JpaLoyaltyRewardRepository extends JpaRepository<LoyaltyReward, UUID>, LoyaltyRewardRepository {
    List<LoyaltyReward> findByProviderId(UUID providerId);
    List<LoyaltyReward> findByProviderIdAndIsActive(UUID providerId, boolean isActive);
}
