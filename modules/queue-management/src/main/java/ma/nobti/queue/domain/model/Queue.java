package ma.nobti.queue.domain.model;

import org.hibernate.annotations.SQLRestriction;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Entity
@Table(name = "queue")
@Getter
@NoArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Queue {

    @Id
    @GeneratedValue
    @EqualsAndHashCode.Include
    @Setter
    private UUID id;

    @Column(nullable = false)
    private UUID providerId;

    @Enumerated(EnumType.STRING)
    @Setter
    @Column(nullable = false, length = 20)
    private QueueStatus status;

    @OneToMany(mappedBy = "queue", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    @SQLRestriction("status IN ('WAITING', 'NOTIFIED', 'ACTIVE')")
    @JsonIgnore
    @Setter(AccessLevel.NONE)
    private List<QueueMember> members = new ArrayList<>(); // finished members are not loaded

    @Column(nullable = false)
    private Instant createdAt;

    @Setter
    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    public Queue(UUID providerId) {
        this.providerId = providerId;
        this.status = QueueStatus.ACTIVE;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public static Queue create(UUID providerId) {
        return new Queue(providerId);
    }

    public QueueMember addMember(UUID clientId, Duration estimatedDuration, String serviceId) {
        return addMember(clientId, estimatedDuration, serviceId, null, null, 1);
    }

    /** Adds a client at the end of the line. */
    public QueueMember addMember(UUID clientId, Duration estimatedDuration, String serviceId, UUID employeeId, UUID groupId, int groupSize) {
        if (status != QueueStatus.ACTIVE) {
            throw new IllegalStateException("Queue is not open");
        }
        checkDuplicate(clientId);
        QueueMember member = new QueueMember(this, clientId, getActiveMembers().size() + 1, estimatedDuration,
                Instant.now(), serviceId, employeeId, groupId, groupSize);
        members.add(member);
        recalculatePositions();
        this.updatedAt = Instant.now();
        return member;
    }

    /** Moves a waiting client behind the others of the same priority and ahead of lower ones. */
    public void changePriority(UUID memberId, QueuePriority priority) {
        ensureActive();
        QueueMember member = findMember(memberId)
                .filter(m -> m.isActive() && m.getStatus() != QueueMemberStatus.ACTIVE)
                .orElseThrow(() -> new IllegalStateException("Only a waiting client can get another priority"));
        member.setPriority(priority);
        recalculatePositions();
        this.updatedAt = Instant.now();
    }

    /**
     * Ends the visits that started before the given time, for clients nobody called or checked out.
     *
     * @return the clients whose visit ended
     */
    public List<QueueMember> cancelMembersOlderThan(Instant cutoff) {
        List<QueueMember> old = getActiveMembers().stream().filter(m -> m.getCreatedAt().isBefore(cutoff)).toList();
        old.forEach(QueueMember::cancel);
        recalculatePositions();
        return old;
    }

    /**
     * Removes (cancels) a member. If the member being served leaves or no-shows, the next waiting
     * client is promoted so the queue does not stall until the provider manually advances.
     *
     * @return the promoted member, if one was activated, so the caller can notify them.
     */
    public Optional<QueueMember> removeMember(UUID memberId) {
        ensureActive();
        boolean removed = members.removeIf(m -> m.getId().equals(memberId) && m.cancel());
        if (!removed) {
            throw new IllegalArgumentException("Queue member not found or cannot be cancelled");
        }
        Optional<QueueMember> promoted = Optional.empty();
        boolean stillServing = members.stream().anyMatch(m -> m.getStatus() == QueueMemberStatus.ACTIVE);
        if (!stillServing) {
            Optional<QueueMember> next = members.stream()
                    .filter(m -> m.getStatus() == QueueMemberStatus.WAITING || m.getStatus() == QueueMemberStatus.NOTIFIED)
                    .min(Comparator.comparingInt(QueueMember::getPosition));
            if (next.isPresent()) {
                next.get().activate();
                promoted = next;
            }
        }
        recalculatePositions();
        this.updatedAt = Instant.now();
        return promoted;
    }

    public void advanceToNext() {
        ensureActive();
        members.stream()
                .filter(m -> m.getStatus() == QueueMemberStatus.ACTIVE)
                .findFirst()
                .ifPresent(QueueMember::complete);

        members.stream()
                .filter(m -> m.getStatus() == QueueMemberStatus.WAITING
                        || m.getStatus() == QueueMemberStatus.NOTIFIED)
                .min(Comparator.comparingInt(QueueMember::getPosition))
                .ifPresent(QueueMember::activate);

        recalculatePositions();
        this.updatedAt = Instant.now();
    }

    public void startService(UUID memberId) {
        ensureActive();
        members.stream()
                .filter(m -> m.getId().equals(memberId))
                .findFirst()
                .ifPresent(QueueMember::activate);
        this.updatedAt = Instant.now();
    }

    public void pause() {
        this.status = QueueStatus.PAUSED;
        this.updatedAt = Instant.now();
    }

    public void resume() {
        this.status = QueueStatus.ACTIVE;
        this.updatedAt = Instant.now();
    }

    public void close() {
        this.status = QueueStatus.CLOSED;
        this.updatedAt = Instant.now();
    }

    public int getWaitingCount() {
        return (int) members.stream()
                .filter(m -> m.getStatus() == QueueMemberStatus.WAITING || m.getStatus() == QueueMemberStatus.NOTIFIED)
                .count();
    }

    public Optional<QueueMember> findMember(UUID memberId) {
        return members.stream()
                .filter(m -> m.getId().equals(memberId))
                .findFirst();
    }

    public Optional<QueueMember> findMemberByClient(UUID clientId) {
        return members.stream()
                .filter(m -> m.getClientId().equals(clientId) && m.isActive())
                .findFirst();
    }

    private void ensureActive() {
        if (status != QueueStatus.ACTIVE && status != QueueStatus.PAUSED) {
            throw new IllegalStateException("Queue is not active");
        }
    }

    private void checkDuplicate(UUID clientId) {
        boolean alreadyJoined = members.stream()
                .anyMatch(m -> m.getClientId().equals(clientId) && m.isActive());
        if (alreadyJoined) {
            throw new IllegalStateException("Client already in queue");
        }
    }

    private void recalculatePositions() {
        // The client being served stays first, then EMERGENCY > URGENT > NORMAL, then the order of arrival.
        Comparator<QueueMember> byPriority = Comparator
                .comparing((QueueMember m) -> m.getStatus() != QueueMemberStatus.ACTIVE)
                .thenComparingInt(m -> -m.getPriority().ordinal());
        List<QueueMember> active = members.stream()
                .filter(QueueMember::isActive)
                .sorted(byPriority.thenComparingInt(QueueMember::getPosition))
                .toList();

        Instant nextStart = Instant.now();
        for (int i = 0; i < active.size(); i++) {
            QueueMember member = active.get(i);
            member.setPosition(i + 1);
            if (member.getStatus() == QueueMemberStatus.WAITING || member.getStatus() == QueueMemberStatus.NOTIFIED) {
                member.setEstimatedStartTime(nextStart);
                nextStart = nextStart.plus(member.getEstimatedDuration());
            } else if (member.getStatus() == QueueMemberStatus.ACTIVE && member.getEstimatedStartTime() != null) {
                nextStart = nextStart.plus(member.getEstimatedDuration());
            }
        }
    }

    public List<QueueMember> getActiveMembers() {
        return members.stream()
                .filter(QueueMember::isActive)
                .sorted(Comparator.comparingInt(QueueMember::getPosition))
                .toList();
    }
}
