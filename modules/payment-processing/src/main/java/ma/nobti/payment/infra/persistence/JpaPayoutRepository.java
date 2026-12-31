package ma.nobti.payment.infra.persistence;

import ma.nobti.payment.domain.model.Payout;
import ma.nobti.payment.domain.model.PayoutStatus;
import ma.nobti.payment.domain.port.PayoutRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaPayoutRepository extends JpaRepository<Payout, UUID>, PayoutRepository {

    Page<Payout> findByProviderId(UUID providerId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payout p WHERE p.id = :id")
    Optional<Payout> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Payout> findByStripeTransferId(String stripeTransferId);

    List<Payout> findByProviderIdAndStatus(UUID providerId, PayoutStatus status);
}
