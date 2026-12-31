package ma.nobti.identity.application.service;

import ma.nobti.identity.domain.model.OtpChannel;

public record OtpVerificationResult(String target, OtpChannel channel) {}
