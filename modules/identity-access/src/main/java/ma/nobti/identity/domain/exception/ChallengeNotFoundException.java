package ma.nobti.identity.domain.exception;

import ma.nobti.shared.domain.exception.DomainException;
import ma.nobti.shared.domain.exception.ErrorCode;

public class ChallengeNotFoundException extends DomainException {
    public ChallengeNotFoundException(String message) {
        super(ErrorCode.OTP_CHALLENGE_NOT_FOUND, message);
    }
}
