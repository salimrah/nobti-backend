package ma.nobti.provider.infra.adapter;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import ma.nobti.booking.domain.port.AppointmentNamesPort;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class AppointmentNamesAdapter implements AppointmentNamesPort {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Map<UUID, String> providerNames(Collection<UUID> providerIds) {
        return names("SELECT p.id, p.name FROM Provider p WHERE p.id IN :ids", providerIds);
    }

    @Override
    public Map<UUID, String> serviceNames(Collection<UUID> serviceIds) {
        return names("SELECT s.id, s.name FROM ProviderService s WHERE s.id IN :ids", serviceIds);
    }

    private Map<UUID, String> names(String query, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return entityManager.createQuery(query, Object[].class)
                .setParameter("ids", ids)
                .getResultList().stream()
                .collect(Collectors.toMap(row -> (UUID) row[0], row -> (String) row[1]));
    }
}
