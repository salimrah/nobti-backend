package ma.nobti.queue.infra.persistence;

import ma.nobti.queue.domain.model.Queue;
import ma.nobti.queue.domain.port.QueueRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface JpaQueueRepository extends JpaRepository<Queue, UUID>, QueueRepository, QueueLocking {

    @Query("SELECT DISTINCT q FROM Queue q LEFT JOIN FETCH q.members WHERE q.providerId = :providerId")
    Optional<Queue> findByProviderId(UUID providerId);

    @Query("SELECT COUNT(m) FROM QueueMember m")
    long countAllMembers();
}
