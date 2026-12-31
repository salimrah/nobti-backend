package ma.nobti.queue;

import ma.nobti.queue.domain.model.Queue;
import ma.nobti.queue.domain.model.QueueMember;
import ma.nobti.queue.domain.model.QueueMemberStatus;
import ma.nobti.queue.domain.model.QueuePriority;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pure-domain regression tests for queue position assignment. These guard against the priority
 * inversion and duplicate-position bugs that previously caused 23505 constraint violations.
 */
class QueuePositionTest {

    private final UUID providerId = UUID.randomUUID();

    private QueueMember add(Queue queue, QueuePriority priority) {
        QueueMember member = queue.addMember(UUID.randomUUID(), Duration.ofMinutes(15), null);
        ReflectionTestUtils.setField(member, "id", UUID.randomUUID());
        if (priority != QueuePriority.NORMAL) {
            queue.changePriority(member.getId(), priority);
        }
        return member;
    }

    @Test
    @DisplayName("Emergency members are positioned ahead of urgent and normal members")
    void higherPriorityIsPositionedFirst() {
        Queue queue = Queue.create(providerId);
        add(queue, QueuePriority.NORMAL);
        add(queue, QueuePriority.URGENT);
        add(queue, QueuePriority.EMERGENCY);

        var active = queue.getActiveMembers();

        assertThat(active).extracting(QueueMember::getPriority)
                .containsExactly(QueuePriority.EMERGENCY, QueuePriority.URGENT, QueuePriority.NORMAL);
        assertThat(active).extracting(QueueMember::getPosition).containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("When the serving client leaves, the next waiting client is promoted")
    void leavingServingMemberPromotesNext() {
        Queue queue = Queue.create(providerId);
        var first = queue.addMember(UUID.randomUUID(), Duration.ofMinutes(15), null);
        var second = queue.addMember(UUID.randomUUID(), Duration.ofMinutes(15), null);
        ReflectionTestUtils.setField(first, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(second, "id", UUID.randomUUID());

        queue.advanceToNext(); // activates the first (serving)
        assertThat(queue.getActiveMembers()).extracting(QueueMember::getStatus)
                .contains(QueueMemberStatus.ACTIVE);

        var promoted = queue.removeMember(first.getId()); // the serving client leaves

        assertThat(promoted).isPresent();
        assertThat(promoted.get().getId()).isEqualTo(second.getId());
        assertThat(queue.getActiveMembers()).extracting(QueueMember::getStatus)
                .contains(QueueMemberStatus.ACTIVE);
        assertThat(queue.getActiveMembers()).extracting(QueueMember::getId).contains(second.getId());
    }

    @Test
    @DisplayName("The line starts at 1 again after advancing the queue")
    void lineIsRenumberedAfterAdvance() {
        Queue queue = Queue.create(providerId);
        add(queue, QueuePriority.NORMAL);
        add(queue, QueuePriority.NORMAL);

        queue.advanceToNext(); // activate the first waiting member
        queue.advanceToNext(); // complete it and activate the next one

        assertThat(queue.getActiveMembers())
                .extracting(QueueMember::getPosition)
                .containsExactly(1);
    }

    @Test
    @DisplayName("Nobody gets ahead of the client being served")
    void servedClientStaysFirst() {
        Queue queue = Queue.create(providerId);
        var served = add(queue, QueuePriority.NORMAL);
        queue.advanceToNext();
        var urgent = add(queue, QueuePriority.EMERGENCY);

        assertThat(queue.getActiveMembers()).containsExactly(served, urgent);
        assertThatThrownBy(() -> queue.changePriority(served.getId(), QueuePriority.URGENT))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("The next client is the first in line, not the first that was added")
    void advanceFollowsThePriority() {
        Queue queue = Queue.create(providerId);
        add(queue, QueuePriority.NORMAL);
        var urgent = add(queue, QueuePriority.URGENT);

        queue.advanceToNext();

        assertThat(urgent.getStatus()).isEqualTo(QueueMemberStatus.ACTIVE);
    }

    @Test
    @DisplayName("Cancelling abandoned visits closes the gaps in the line")
    void abandonedMembersLeaveNoGaps() {
        Queue queue = Queue.create(providerId);
        var old = add(queue, QueuePriority.NORMAL);
        var recent = add(queue, QueuePriority.NORMAL);
        ReflectionTestUtils.setField(old, "createdAt", Instant.now().minus(Duration.ofHours(3)));

        assertThat(queue.cancelMembersOlderThan(Instant.now().minus(Duration.ofHours(2)))).hasSize(1);

        assertThat(queue.getActiveMembers()).containsExactly(recent);
        assertThat(recent.getPosition()).isOne();
    }
}
