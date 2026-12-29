package ma.nobti.app.notification;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.User;
import ma.nobti.identity.domain.repository.UserRepository;
import ma.nobti.notification.domain.port.NotificationRecipientPort;
import ma.nobti.user.domain.model.UserProfile;
import ma.nobti.user.domain.port.UserProfileRepository;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class NotificationRecipientAdapter implements NotificationRecipientPort {

    private final UserRepository users;
    private final UserProfileRepository profiles;

    @Override
    public Optional<String> email(UUID userId) {
        return users.findById(userId)
                .map(User::getEmail)
                .filter(value -> value != null && !value.isBlank());
    }

    @Override
    public Optional<String> phone(UUID userId) {
        return users.findById(userId)
                .map(User::getPhone)
                .filter(value -> value != null && !value.isBlank());
    }

    @Override
    public Optional<String> language(UUID userId) {
        return profiles.findByUserId(userId).map(UserProfile::getPreferredLanguage);
    }
}
