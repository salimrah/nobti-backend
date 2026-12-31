package ma.nobti.user.infra.persistence;

import ma.nobti.user.domain.model.UserProfile;
import ma.nobti.user.domain.port.UserProfileRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface JpaUserProfileRepository extends JpaRepository<UserProfile, UUID>, UserProfileRepository {

    Optional<UserProfile> findByUserId(UUID userId);

    void deleteByUserId(UUID userId);
}
