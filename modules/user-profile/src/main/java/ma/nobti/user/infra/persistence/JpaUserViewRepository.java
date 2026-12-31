package ma.nobti.user.infra.persistence;

import ma.nobti.user.domain.model.UserView;
import ma.nobti.user.domain.port.UserViewRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface JpaUserViewRepository extends JpaRepository<UserView, UUID>, UserViewRepository {
}
