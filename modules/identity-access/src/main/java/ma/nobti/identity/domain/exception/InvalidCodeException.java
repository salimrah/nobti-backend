package ma.nobti.identity.domain.exception;

import ma.nobti.shared.domain.exception.DomainException;
import ma.nobti.shared.domain.exception.ErrorCode;

public class InvalidCodeException extends DomainException {
    public InvalidCodeException(String message) {
        super(ErrorCode.OTP_INVALID_CODE, message);
    }
}
