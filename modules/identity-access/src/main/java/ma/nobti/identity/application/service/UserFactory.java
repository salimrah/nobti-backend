package ma.nobti.identity.application.service;

import ma.nobti.identity.domain.port.UserRolePort;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.User;
import ma.nobti.identity.domain.port.UserProfileProvisioningPort;
import ma.nobti.identity.domain.port.UserRepository;
import org.springframework.stereotype.Service;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.domain.event.UserSignedUpEvent;
import ma.nobti.shared.domain.model.OnboardingStatus;
import ma.nobti.shared.domain.model.UserStatus;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserFactory {

    private final UserRepository userRepository;
    private final UserProfileProvisioningPort userProfileProvisioning;
    private final EventBus eventBus;
    private final UserRolePort userRolePort;

    public User createWithEmail(String email, String emailHash) {
        var user = userRepository.save(User.builder()
                .id(UUID.randomUUID())
                .email(email)
                .emailHash(emailHash)
                .emailVerified(true)
                .status(UserStatus.ACTIVE)
                .build());
        userProfileProvisioning.createProfile(user.getId(), null, null, null);
        userRolePort.assignRole(user.getId(), "USER");
        eventBus.publish(new UserSignedUpEvent(
                user.getId().toString(), email, null, UserStatus.ACTIVE, user.getOnboardingStatus()));
        return user;
    }

    public User createWithPhone(String phone, String phoneHash) {
        var user = userRepository.save(User.builder()
                .id(UUID.randomUUID())
                .phone(phone)
                .phoneHash(phoneHash)
                .phoneVerified(true)
                .status(UserStatus.ACTIVE)
                .build());
        userProfileProvisioning.createProfile(user.getId(), null, null, null);
        userRolePort.assignRole(user.getId(), "USER");
        eventBus.publish(new UserSignedUpEvent(
                user.getId().toString(), null, phone, UserStatus.ACTIVE, user.getOnboardingStatus()));
        return user;
    }
}
