package ma.nobti.queue.infra.persistence;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.repository.Modifying;
import java.util.Collection;
import ma.nobti.queue.domain.model.QueueMember;
import ma.nobti.queue.domain.model.QueueMemberStatus;
import ma.nobti.queue.domain.port.QueueMemberRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface JpaQueueMemberRepository extends JpaRepository<QueueMember, UUID>, QueueMemberRepository {

    List<QueueMember> findByQueueId(UUID queueId);

    Page<QueueMember> findByQueueId(UUID queueId, Pageable pageable);

    Page<QueueMember> findByQueueIdAndStatusIn(UUID queueId, java.util.Collection<QueueMemberStatus> statuses, Pageable pageable);

    @Query("SELECT m FROM QueueMember m JOIN FETCH m.queue WHERE m.status = :status AND m.estimatedStartTime <= :threshold")
    List<QueueMember> findDueForReminder(
            @Param("status") QueueMemberStatus status,
            @Param("threshold") Instant threshold);

    @Query("SELECT COUNT(m) FROM QueueMember m WHERE m.queue.id = :queueId AND m.status = 'COMPLETED' AND m.actualDuration IS NOT NULL")
    int countMeasuredVisits(@Param("queueId") UUID queueId);

    @Query("SELECT DISTINCT m.queue.providerId FROM QueueMember m WHERE m.status IN :statuses AND m.createdAt < :cutoff")
    List<UUID> findProvidersWithMembersBefore(@Param("statuses") Collection<QueueMemberStatus> statuses,
                                              @Param("cutoff") Instant cutoff);

    @Transactional
    @Modifying
    @Query("DELETE FROM QueueMember m WHERE m.status IN :statuses AND m.createdAt < :cutoff")
    int deleteFinishedBefore(@Param("statuses") Collection<QueueMemberStatus> statuses, @Param("cutoff") Instant cutoff);
}
