package ma.nobti.identity.domain.service;

import ma.nobti.identity.domain.model.OtpChannel;

public record OtpVerificationResult(String target, OtpChannel channel) {}
