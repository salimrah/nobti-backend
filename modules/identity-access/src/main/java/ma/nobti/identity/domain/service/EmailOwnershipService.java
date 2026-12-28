package ma.nobti.identity.domain.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.User;
import ma.nobti.identity.domain.repository.CredentialPasswordRepository;
import ma.nobti.identity.domain.repository.UserRepository;
import ma.nobti.shared.DomainService;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.domain.model.UserStatus;
import ma.nobti.shared.domain.event.UserStatusChangedEvent;

/** The only place that turns a pending account into an active one, except for an administrator. */
@DomainService
@RequiredArgsConstructor
public class EmailOwnershipService {

    private final UserRepository users;
    private final CredentialPasswordRepository passwords;
    private final EventBus eventBus;

    /**
     * Call when someone has shown that the account's email address is theirs. Never lifts a suspension.
     *
     * @param keepPassword false if the password may come from someone else. Anyone can sign up with a
     *                     foreign address, and must not get in once its owner starts using the account.
     */
    public void proven(User user, boolean keepPassword) {
        if (!user.isEmailVerified()) {
            user.setEmailVerified(true);
            if (!keepPassword) {
                passwords.findByUserId(user.getId()).ifPresent(passwords::delete);
            }
        }
        if (user.getStatus() == UserStatus.PENDING) {
            user.setStatus(UserStatus.ACTIVE);
            eventBus.publish(new UserStatusChangedEvent(user.getId(), UserStatus.PENDING, UserStatus.ACTIVE));
        }
        users.save(user);
    }
}
