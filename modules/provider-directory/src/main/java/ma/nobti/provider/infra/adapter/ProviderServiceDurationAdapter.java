package ma.nobti.provider.infra.adapter;

import ma.nobti.queue.domain.port.ServiceDurationEstimator;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Duration;
import java.util.UUID;

@Component
public class ProviderServiceDurationAdapter implements ServiceDurationEstimator {

    private static final Duration DEFAULT_DURATION = Duration.ofMinutes(30);

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Duration estimate(UUID providerId, String serviceId) {
        if (serviceId == null) return DEFAULT_DURATION;
        UUID id;
        try {
            id = UUID.fromString(serviceId);
        } catch (IllegalArgumentException e) {
            return DEFAULT_DURATION; // the id comes from the client, so it can be anything
        }
        return entityManager.createQuery("SELECT s.duration FROM ProviderService s "
                        + "WHERE s.id = :id AND s.provider.id = :providerId", Duration.class)
                .setParameter("id", id)
                .setParameter("providerId", providerId)
                .getResultList().stream()
                .filter(Duration::isPositive)
                .findFirst()
                .orElse(DEFAULT_DURATION);
    }

    @Override
    public Duration getDefaultDuration() {
        return DEFAULT_DURATION;
    }
}
