package ma.nobti.identity.infra.persistence;

import ma.nobti.identity.domain.model.VerificationChallenge;
import ma.nobti.identity.domain.port.VerificationChallengeRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface JpaVerificationChallengeRepository extends JpaRepository<VerificationChallenge, UUID>, VerificationChallengeRepository {
}
