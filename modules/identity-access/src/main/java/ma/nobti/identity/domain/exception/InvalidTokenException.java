package ma.nobti.identity.domain.exception;

import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.ValidationException;

/** A social login token that could not be verified. */
public class InvalidTokenException extends ValidationException {

    public InvalidTokenException(String msg) {
        super(ErrorCode.AUTH_TOKEN_INVALID, msg);
    }

    public InvalidTokenException(String msg, Exception e) {
        this(msg);
        initCause(e);
    }
}
