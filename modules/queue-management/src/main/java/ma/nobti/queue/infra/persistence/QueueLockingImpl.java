package ma.nobti.queue.infra.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import ma.nobti.queue.domain.model.Queue;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

class QueueLockingImpl implements QueueLocking {

    private static final String BY_PROVIDER = "SELECT q FROM Queue q WHERE q.providerId = :providerId";

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Optional<Queue> lockByProviderId(UUID providerId) {
        // Drop a copy read earlier in this transaction: it may be older than the lock.
        query(providerId).getResultList().forEach(entityManager::detach);
        // Rather a clear conflict than a request that holds a database connection for minutes.
        entityManager.createNativeQuery("SELECT set_config('lock_timeout', '10s', true)").getSingleResult();
        List<Queue> locked = query(providerId).setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
        return locked.stream().findFirst();
    }

    @Override
    public Queue lockOrCreate(UUID providerId) {
        return lockByProviderId(providerId).orElseGet(() -> {
            // Two clients can be first at the same time; the second one then uses the queue of the first.
            entityManager.createNativeQuery("""
                    INSERT INTO queue (id, provider_id, status, version, created_at, updated_at)
                    VALUES (:id, :providerId, 'ACTIVE', 0, :now, :now) ON CONFLICT (provider_id) DO NOTHING""")
                    .setParameter("id", UUID.randomUUID())
                    .setParameter("providerId", providerId)
                    .setParameter("now", Instant.now())
                    .executeUpdate();
            return lockByProviderId(providerId).orElseThrow();
        });
    }

    private jakarta.persistence.TypedQuery<Queue> query(UUID providerId) {
        return entityManager.createQuery(BY_PROVIDER, Queue.class).setParameter("providerId", providerId);
    }
}
