package ma.nobti.identity.domain.port;

import ma.nobti.identity.domain.model.OtpChannel;

public interface OtpTargetNormalizer {
    String normalize(String target, OtpChannel channel);
}
