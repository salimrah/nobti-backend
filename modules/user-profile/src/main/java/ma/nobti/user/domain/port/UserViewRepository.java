package ma.nobti.user.domain.port;

import ma.nobti.user.domain.model.UserView;

import java.util.Optional;
import java.util.UUID;

public interface UserViewRepository {
    Optional<UserView> findById(UUID userId);
    UserView save(UserView userView);
    void deleteById(UUID userId);
}
