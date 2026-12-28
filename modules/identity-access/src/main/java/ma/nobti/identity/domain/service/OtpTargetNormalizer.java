package ma.nobti.identity.domain.service;

import ma.nobti.identity.domain.model.OtpChannel;

public interface OtpTargetNormalizer {
    String normalize(String target, OtpChannel channel);
}
