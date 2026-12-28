package ma.nobti.queue.domain.port.service;

import ma.nobti.queue.domain.model.QueueMember;
import ma.nobti.queue.domain.model.QueueMemberStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface QueueMemberRepository {

    QueueMember save(QueueMember member);

    Optional<QueueMember> findById(UUID id);

    List<QueueMember> findByQueueId(UUID queueId);

    Page<QueueMember> findByQueueId(UUID queueId, Pageable pageable);

    /** Paged query filtered to the given statuses (e.g. only active members). */
    Page<QueueMember> findByQueueIdAndStatusIn(UUID queueId, Collection<QueueMemberStatus> statuses, Pageable pageable);

    List<QueueMember> findDueForReminder(QueueMemberStatus status, Instant threshold);

    List<QueueMember> findByQueueIdAndCreatedAtAfter(UUID queueId, Instant since);

    List<QueueMember> findByClientIdAndCreatedAtAfter(UUID clientId, Instant since);

    List<QueueMember> findByClientIdAndStatusIn(UUID clientId, Collection<QueueMemberStatus> statuses);

    /** Visits with a measured duration, the basis of the wait estimate. */
    int countMeasuredVisits(UUID queueId);

    List<UUID> findProvidersWithMembersBefore(Collection<QueueMemberStatus> statuses, Instant cutoff);

    int deleteFinishedBefore(Collection<QueueMemberStatus> statuses, Instant cutoff);
}
