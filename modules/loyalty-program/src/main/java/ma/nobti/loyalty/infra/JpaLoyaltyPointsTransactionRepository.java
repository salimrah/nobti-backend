package ma.nobti.loyalty.infra;

import ma.nobti.loyalty.domain.model.LoyaltyPointsTransaction;
import ma.nobti.loyalty.domain.port.LoyaltyPointsTransactionRepository;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data adapter for {@link LoyaltyPointsTransactionRepository}.
 */
public interface JpaLoyaltyPointsTransactionRepository
        extends JpaRepository<LoyaltyPointsTransaction, java.util.UUID>, LoyaltyPointsTransactionRepository {

    @Override
    default LoyaltyPointsTransaction saveTransaction(LoyaltyPointsTransaction transaction) {
        return save(transaction);
    }
}
