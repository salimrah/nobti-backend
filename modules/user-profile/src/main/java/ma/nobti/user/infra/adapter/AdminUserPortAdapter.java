package ma.nobti.user.infra.adapter;

import ma.nobti.shared.domain.port.AdminUserPort;
import ma.nobti.user.domain.port.UserRoleRepository;
import org.springframework.stereotype.Component;

@Component
public class AdminUserPortAdapter implements AdminUserPort {

    private final UserRoleRepository userRoleRepository;

    public AdminUserPortAdapter(UserRoleRepository userRoleRepository) {
        this.userRoleRepository = userRoleRepository;
    }

    @Override
    public long countProviders() {
        return userRoleRepository.countByRoleName("PROVIDER");
    }
}
