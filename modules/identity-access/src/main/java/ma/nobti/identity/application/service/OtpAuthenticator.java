package ma.nobti.identity.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.application.dto.OtpVerifyRequest;
import ma.nobti.identity.domain.event.UserAuthenticatedEvent;
import ma.nobti.identity.domain.model.AuthMethod;
import ma.nobti.identity.application.dto.AuthToken;
import ma.nobti.identity.domain.model.User;
import org.springframework.stereotype.Service;
import ma.nobti.shared.domain.event.EventBus;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OtpAuthenticator implements Authenticator<OtpVerifyRequest, AuthToken> {
    private final OtpService otpService;
    private final LoginCompletionService loginCompletion;
    private final AuditService auditService;
    private final EventBus eventBus;
    private final OtpUserResolver otpUserResolver;

    @Override
    public boolean supports(AuthMethod method) {
        return method == AuthMethod.PHONE_OTP || method == AuthMethod.EMAIL_OTP;
    }

    @Override
    @Transactional
    public AuthToken authenticate(OtpVerifyRequest req) {
        var result = otpService.verify(req.challengeId(), req.code());
        User user = otpUserResolver.resolve(result.channel(), result.target());
        auditService.record(user.getId(), "OTP_LOGIN:" + result.channel().name(), null, null);
        eventBus.publish(new UserAuthenticatedEvent(user.getId().toString(), "otp:" + result.channel().name().toLowerCase()));
        return loginCompletion.complete(user, req.deviceId());
    }
}
