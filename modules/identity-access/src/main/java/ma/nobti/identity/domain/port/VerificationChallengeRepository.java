package ma.nobti.identity.domain.port;

import ma.nobti.identity.domain.model.VerificationChallenge;

import java.util.Optional;

public interface VerificationChallengeRepository {
    VerificationChallenge save(VerificationChallenge verificationChallenge);
    Optional<VerificationChallenge> findByChallengeTypeAndCodeHashAndConsumedAtIsNull(String challengeType, String codeHash);
}
