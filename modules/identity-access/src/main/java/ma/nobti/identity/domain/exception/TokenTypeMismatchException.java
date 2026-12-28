package ma.nobti.identity.domain.exception;

import ma.nobti.shared.domain.exception.DomainException;
import ma.nobti.shared.domain.exception.ErrorCode;

public class TokenTypeMismatchException extends DomainException {
    public TokenTypeMismatchException() {
        super(ErrorCode.AUTH_TOKEN_INVALID, "Token type mismatch");
    }
}
