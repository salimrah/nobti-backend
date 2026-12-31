package ma.nobti.identity.application.service;

import ma.nobti.identity.domain.port.HashService;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.OtpChannel;
import ma.nobti.identity.domain.model.User;
import ma.nobti.identity.domain.port.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class OtpUserResolver {

    private final UserRepository users;
    private final UserFactory userFactory;
    private final HashService hashService;
    private final EmailOwnershipService emailOwnership;

    @Transactional
    public User resolve(OtpChannel channel, String target) {
        return switch (channel) {
            case EMAIL -> resolveEmail(target);
            case SMS, WHATSAPP -> resolvePhone(target);
        };
    }

    private User resolveEmail(String email) {
        var normalized = email.toLowerCase(Locale.ROOT);
        var hash = hashService.hash(normalized);
        var user = users.findByEmailHash(hash)
                .orElseGet(() -> userFactory.createWithEmail(email, hash));
        if (!user.isEmailVerified()) {
            emailOwnership.proven(user, false);
        }
        return user;
    }

    private User resolvePhone(String phone) {
        var hash = hashService.hash(phone);
        var user = users.findByPhoneHash(hash)
                .orElseGet(() -> userFactory.createWithPhone(phone, hash));
        if (!user.isPhoneVerified()) {
            user.setPhoneVerified(true);
            users.save(user);
        }
        return user;
    }
}
