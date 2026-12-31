package ma.nobti.identity.infra.listener;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.application.port.TokenPort;
import ma.nobti.identity.domain.port.CredentialPasswordRepository;
import ma.nobti.identity.domain.port.UserIdentityRepository;
import ma.nobti.identity.domain.port.UserRepository;
import ma.nobti.identity.application.service.AuditService;
import ma.nobti.shared.domain.event.AccountDeletionRequested;
import ma.nobti.shared.domain.event.UserStatusChangedEvent;
import ma.nobti.shared.domain.model.UserStatus;
import ma.nobti.shared.domain.event.EventBus;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;


/** Closes the login. Runs in the transaction of the request, so the account is deleted completely or not at all. */
@Component
@RequiredArgsConstructor
public class AccountDeletionListener {

    private final UserRepository users;
    private final UserIdentityRepository identities;
    private final CredentialPasswordRepository passwords;
    private final TokenPort tokens;
    private final AuditService auditService;
    private final EventBus eventBus;

    @EventListener
    @Transactional
    public void onAccountDeletionRequested(AccountDeletionRequested event) {
        var user = users.findById(event.getUserId()).orElse(null);
        if (user == null || user.getStatus() == UserStatus.DELETED) {
            return;
        }
        tokens.revokeAllUserTokens(user.getId());
        identities.deleteAll(identities.findByUserId(user.getId()));
        passwords.findByUserId(user.getId()).ifPresent(passwords::delete);

        UserStatus oldStatus = user.getStatus();
        user.delete();
        users.save(user);

        auditService.record(user.getId(), "ACCOUNT_DELETED", null, null);
        eventBus.publish(new UserStatusChangedEvent(user.getId(), oldStatus, UserStatus.DELETED));
    }
}
