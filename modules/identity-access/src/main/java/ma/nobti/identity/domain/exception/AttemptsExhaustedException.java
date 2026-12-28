package ma.nobti.identity.domain.exception;

import ma.nobti.shared.domain.exception.DomainException;
import ma.nobti.shared.domain.exception.ErrorCode;

public class AttemptsExhaustedException extends DomainException {
    public AttemptsExhaustedException(String message) {
        super(ErrorCode.OTP_ATTEMPTS_EXHAUSTED, message);
    }
}
