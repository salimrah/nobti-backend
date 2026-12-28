package ma.nobti.loyalty.infra;

import ma.nobti.loyalty.domain.model.LoyaltyRedemption;
import ma.nobti.loyalty.domain.port.LoyaltyRedemptionRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface JpaLoyaltyRedemptionRepository extends JpaRepository<LoyaltyRedemption, UUID>, LoyaltyRedemptionRepository {
    List<LoyaltyRedemption> findByUserId(UUID userId);
    List<LoyaltyRedemption> findByRewardId(UUID rewardId);
}
