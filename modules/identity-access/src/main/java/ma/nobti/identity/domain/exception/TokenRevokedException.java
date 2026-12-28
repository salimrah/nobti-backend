package ma.nobti.identity.domain.exception;

import ma.nobti.shared.domain.exception.DomainException;
import ma.nobti.shared.domain.exception.ErrorCode;

public class TokenRevokedException extends DomainException {
    public TokenRevokedException() {
        super(ErrorCode.AUTH_TOKEN_INVALID, "Token has been revoked");
    }
}
