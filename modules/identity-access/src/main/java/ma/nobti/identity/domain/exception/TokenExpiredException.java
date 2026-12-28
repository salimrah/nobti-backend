package ma.nobti.identity.domain.exception;

import ma.nobti.shared.domain.exception.DomainException;
import ma.nobti.shared.domain.exception.ErrorCode;

public class TokenExpiredException extends DomainException {
    public TokenExpiredException() {
        super(ErrorCode.AUTH_TOKEN_EXPIRED, "Token has expired");
    }
}
