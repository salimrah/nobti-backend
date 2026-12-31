package ma.nobti.queue;

import ma.nobti.queue.application.service.QueueActivity;
import ma.nobti.queue.application.service.QueueApplicationService;
import ma.nobti.queue.application.service.QueueQueryService;
import ma.nobti.queue.domain.model.LeaveReason;
import ma.nobti.queue.domain.model.Queue;
import ma.nobti.queue.domain.model.QueueMember;
import ma.nobti.queue.domain.model.QueueMemberStatus;
import ma.nobti.queue.domain.model.QueuePriority;
import ma.nobti.queue.domain.model.QueueStatus;
import ma.nobti.queue.domain.port.BusinessHoursPort;
import ma.nobti.queue.domain.port.QueueMemberRepository;
import ma.nobti.queue.domain.port.QueueRepository;
import ma.nobti.queue.domain.port.ServiceDurationEstimator;
import ma.nobti.queue.infra.QueueScheduler;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import ma.nobti.shared.domain.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.springframework.test.util.ReflectionTestUtils;
import org.mockito.stubbing.Answer;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QueueApplicationServiceTest {

    @Mock QueueRepository queueRepository;
    @Mock QueueMemberRepository memberRepository;
    @Mock ServiceDurationEstimator durationEstimator;
    @Mock EventBus eventBus;
    @Mock ActivityLog activity;
    @Mock BusinessHoursPort businessHoursPort;
    @Mock ma.nobti.queue.domain.port.ProviderQueuePolicyPort queuePolicy;
    @Mock QueueScheduler queueScheduler;
    @Mock ma.nobti.queue.domain.port.ClientDisplayNamePort clientDisplayNamePort;
    @Mock ma.nobti.queue.domain.port.QueueStatusPort queueStatusPort;
    @Mock ma.nobti.queue.application.service.QueueWaitlistApplicationService waitlistService;
    @Mock ma.nobti.queue.domain.port.ProviderServiceNamePort serviceNamePort;

    private QueueApplicationService queueApplicationService;
    private QueueQueryService queueQueryService;
    private UUID providerId;
    private UUID clientId;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(queuePolicy.policy(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new ma.nobti.queue.domain.port.ProviderQueuePolicyPort.QueuePolicy(10, true, false));
        queueApplicationService = new QueueApplicationService(queueRepository, memberRepository,
                durationEstimator, eventBus, businessHoursPort, queuePolicy, queueScheduler,
                waitlistService, new QueueActivity(activity), queueStatusPort);
        queueQueryService = new QueueQueryService(queueRepository, memberRepository, clientDisplayNamePort,
                serviceNamePort);
        providerId = UUID.randomUUID();
        clientId = UUID.randomUUID();
    }

    private Queue createQueue() {
        var q = Queue.create(providerId);
        ReflectionTestUtils.setField(q, "id", UUID.randomUUID());
        return q;
    }

    private QueueMember addMember(Queue queue, UUID clientId) {
        var member = queue.addMember(clientId, Duration.ofMinutes(15), null);
        ReflectionTestUtils.setField(member, "id", UUID.randomUUID());
        return member;
    }

    private Queue assignMemberIds(Queue q) {
        q.getActiveMembers().forEach(m -> { if (m.getId() == null) ReflectionTestUtils.setField(m, "id", UUID.randomUUID()); });
        return q;
    }

    private Answer<Queue> withIds() {
        return i -> assignMemberIds((Queue) i.getArgument(0));
    }

    @Test
    @DisplayName("Join queue — opens a queue if none exists")
    void joinQueue_createsNewQueue() {
        when(businessHoursPort.isOpenNow(providerId)).thenReturn(true);
        when(queueRepository.lockOrCreate(providerId)).thenReturn(createQueue());
        when(durationEstimator.getDefaultDuration()).thenReturn(Duration.ofMinutes(15));
        when(queueRepository.save(any(Queue.class))).thenAnswer(i -> {
            var q = (Queue) i.getArgument(0);
            ReflectionTestUtils.setField(q, "id", UUID.randomUUID());
            return assignMemberIds(q);
        });

        var result = queueApplicationService.joinQueue(providerId, clientId, null, null, null, 1);

        assertThat(result).isNotNull();
        assertThat(result.position()).isEqualTo(1);
        verify(eventBus).publish(any());
    }

    @Test
    @DisplayName("Join queue — adds to existing queue")
    void joinQueue_existingQueue() {
        var queue = createQueue();
        when(businessHoursPort.isOpenNow(providerId)).thenReturn(true);
        when(queueRepository.lockOrCreate(providerId)).thenReturn(queue);
        when(durationEstimator.getDefaultDuration()).thenReturn(Duration.ofMinutes(15));
        when(queueRepository.save(any(Queue.class))).thenAnswer(withIds());

        var result = queueApplicationService.joinQueue(providerId, clientId, null, null, null, 1);

        assertThat(result.position()).isEqualTo(1);
        verify(eventBus).publish(any());
    }

    @Test
    @DisplayName("Join queue — when provider is closed throws QUEUE_CLOSED")
    void joinQueue_closed() {
        when(businessHoursPort.isOpenNow(providerId)).thenReturn(false);

        assertThatThrownBy(() -> queueApplicationService.joinQueue(providerId, clientId, null, null, null, 1))
                .isInstanceOf(ValidationException.class)
                .matches(e -> ((ValidationException) e).getErrorCode() == ErrorCode.QUEUE_CLOSED);

        verify(queueRepository, never()).save(any());
    }

    @Test
    @DisplayName("Join queue — uses service duration when serviceId provided")
    void joinQueue_withServiceDuration() {
        var serviceId = "service-1";
        var queue = createQueue();
        when(businessHoursPort.isOpenNow(providerId)).thenReturn(true);
        when(queueRepository.lockOrCreate(providerId)).thenReturn(queue);
        when(durationEstimator.estimate(providerId, serviceId)).thenReturn(Duration.ofMinutes(30));
        when(queueRepository.save(any(Queue.class))).thenAnswer(withIds());

        queueApplicationService.joinQueue(providerId, clientId, serviceId, null, null, 1);

        verify(durationEstimator).estimate(providerId, serviceId);
        verify(durationEstimator, never()).getDefaultDuration();
    }

    @Test
    @DisplayName("Leave queue — removes member and reschedules")
    void leaveQueue_success() {
        var queue = createQueue();
        addMember(queue, clientId);

        when(queueRepository.lockByProviderId(providerId)).thenReturn(Optional.of(queue));
        when(queueRepository.save(any(Queue.class))).thenAnswer(i -> i.getArgument(0));

        queueApplicationService.leaveQueue(providerId, clientId);

        verify(eventBus).publish(any());
    }

    @Test
    @DisplayName("Leave queue — when not in queue throws NotFoundException")
    void leaveQueue_notInQueue() {
        var queue = createQueue();
        when(queueRepository.lockByProviderId(providerId)).thenReturn(Optional.of(queue));

        assertThatThrownBy(() -> queueApplicationService.leaveQueue(providerId, UUID.randomUUID()))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    @DisplayName("Advance queue — completes active, activates next")
    void advanceQueue_success() {
        var queue = createQueue();
        addMember(queue, clientId);
        addMember(queue, UUID.randomUUID());

        when(queueRepository.lockByProviderId(providerId)).thenReturn(Optional.of(queue));
        when(queueRepository.save(any(Queue.class))).thenAnswer(i -> i.getArgument(0));

        queueApplicationService.advanceQueue(providerId);

        assertThat(queue.getActiveMembers().stream().filter(m -> m.getStatus() == QueueMemberStatus.ACTIVE).count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Mark no-show — removes the member and promotes the next")
    void markNoShowPromotesNext() {
        var queue = createQueue();
        var first = addMember(queue, clientId);
        var second = addMember(queue, UUID.randomUUID());
        queue.advanceToNext(); // first becomes ACTIVE (serving)

        when(queueRepository.lockByProviderId(providerId)).thenReturn(Optional.of(queue));
        when(queueRepository.save(any(Queue.class))).thenReturn(queue);

        queueApplicationService.markNoShow(providerId, first.getId());

        assertThat(queue.getActiveMembers()).extracting(QueueMember::getId).contains(second.getId());
        assertThat(queue.getActiveMembers()).extracting(QueueMember::getStatus).contains(QueueMemberStatus.ACTIVE);
        verify(eventBus, atLeastOnce()).publish(any());
    }

    @Test
    @DisplayName("Pause queue — sets status to PAUSED")
    void pauseQueue_success() {
        var queue = createQueue();
        when(queueRepository.lockByProviderId(providerId)).thenReturn(Optional.of(queue));
        when(queueRepository.save(any(Queue.class))).thenAnswer(i -> i.getArgument(0));

        queueApplicationService.pauseQueue(providerId);

        assertThat(queue.getStatus()).isEqualTo(QueueStatus.PAUSED);
    }

    @Test
    @DisplayName("Resume queue — sets status to ACTIVE")
    void resumeQueue_success() {
        var queue = createQueue();
        queue.pause();
        when(queueRepository.lockOrCreate(providerId)).thenReturn(queue);
        when(queueRepository.save(any(Queue.class))).thenAnswer(i -> i.getArgument(0));

        queueApplicationService.resumeQueue(providerId);

        assertThat(queue.getStatus()).isEqualTo(QueueStatus.ACTIVE);
    }

    @Test
    @DisplayName("Close queue — sets status to CLOSED")
    void closeQueue_success() {
        var queue = createQueue();
        when(queueRepository.lockByProviderId(providerId)).thenReturn(Optional.of(queue));
        when(queueRepository.save(any(Queue.class))).thenAnswer(i -> i.getArgument(0));

        queueApplicationService.closeQueue(providerId);

        assertThat(queue.getStatus()).isEqualTo(QueueStatus.CLOSED);
    }

    @Test
    @DisplayName("Queue members expose the client display name (not a raw id)")
    void queueMembersIncludeClientName() {
        var queue = createQueue();
        addMember(queue, clientId);
        when(queueRepository.findByProviderId(providerId)).thenReturn(Optional.of(queue));
        when(clientDisplayNamePort.findDisplayNames(any())).thenReturn(java.util.Map.of(clientId, "Amine"));

        var result = queueQueryService.getQueueMembers(providerId);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).clientName()).isEqualTo("Amine");
    }

    @Test
    @DisplayName("Get queue status — returns status summary")
    void getQueueStatus_success() {
        var queue = createQueue();
        addMember(queue, clientId);
        when(queueRepository.findByProviderId(providerId)).thenReturn(Optional.of(queue));

        var result = queueQueryService.getQueueStatus(providerId);

        assertThat(result.status()).isEqualTo(QueueStatus.ACTIVE);
        assertThat(result.waitingCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Get queue status — queue not found throws exception")
    void getQueueStatus_notFound() {
        when(queueRepository.findByProviderId(providerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> queueQueryService.getQueueStatus(providerId))
                .isInstanceOf(NotFoundException.class)
                .matches(e -> ((NotFoundException) e).getErrorCode() == ErrorCode.QUEUE_NOT_FOUND);
    }

    @Test
    @DisplayName("Join is rejected when the party exceeds the provider's max party size")
    void joinQueue_rejectsPartyOverMax() {
        when(businessHoursPort.isOpenNow(providerId)).thenReturn(true);
        when(queuePolicy.policy(providerId))
                .thenReturn(new ma.nobti.queue.domain.port.ProviderQueuePolicyPort.QueuePolicy(2, true, false));

        assertThatThrownBy(() -> queueApplicationService.joinQueue(providerId, clientId, null, null, null, 5))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("Join is rejected when walk-ins are disabled for the provider")
    void joinQueue_rejectsWhenWalkInsDisabled() {
        when(businessHoursPort.isOpenNow(providerId)).thenReturn(true);
        when(queuePolicy.policy(providerId))
                .thenReturn(new ma.nobti.queue.domain.port.ProviderQueuePolicyPort.QueuePolicy(10, false, false));

        assertThatThrownBy(() -> queueApplicationService.joinQueue(providerId, clientId, null, null, null, 1))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("A paused queue cannot be joined")
    void joinQueue_paused() {
        var queue = createQueue();
        queue.pause();
        when(businessHoursPort.isOpenNow(providerId)).thenReturn(true);
        when(queueRepository.lockOrCreate(providerId)).thenReturn(queue);

        assertThatThrownBy(() -> queueApplicationService.joinQueue(providerId, clientId, null, null, null, 1))
                .isInstanceOf(ValidationException.class).hasMessageContaining("paused");
    }

    @Test
    @DisplayName("The provider can change a priority only with the priority queue turned on")
    void changePriorityNeedsTheSetting() {
        var queue = createQueue();
        addMember(queue, UUID.randomUUID());
        var second = addMember(queue, clientId);

        assertThatThrownBy(() -> queueApplicationService.changePriority(providerId, second.getId(), QueuePriority.URGENT))
                .isInstanceOf(ValidationException.class);

        when(queuePolicy.policy(providerId))
                .thenReturn(new ma.nobti.queue.domain.port.ProviderQueuePolicyPort.QueuePolicy(10, true, true));
        when(queueRepository.lockByProviderId(providerId)).thenReturn(Optional.of(queue));
        queueApplicationService.changePriority(providerId, second.getId(), QueuePriority.URGENT);

        assertThat(second.getPosition()).isOne();
    }

    private List<ActivityEvent> recorded(ActivityName name) {
        ArgumentCaptor<ActivityEvent> events = ArgumentCaptor.forClass(ActivityEvent.class);
        verify(activity, atLeast(0)).record(events.capture());
        return events.getAllValues().stream().filter(event -> event.name() == name).toList();
    }

    private Queue lockedQueue(UUID... clients) {
        var queue = createQueue();
        for (UUID client : clients) {
            addMember(queue, client);
        }
        lenient().when(queueRepository.lockByProviderId(providerId)).thenReturn(Optional.of(queue));
        return queue;
    }

    @Test
    @DisplayName("Joining records what was promised")
    void joiningIsRecorded() {
        var queue = createQueue();
        addMember(queue, UUID.randomUUID());
        when(businessHoursPort.isOpenNow(providerId)).thenReturn(true);
        when(queueRepository.lockOrCreate(providerId)).thenReturn(queue);
        when(durationEstimator.getDefaultDuration()).thenReturn(Duration.ofMinutes(15));
        when(queueRepository.save(any(Queue.class))).thenAnswer(withIds());
        when(waitlistService.markConverted(providerId, clientId)).thenReturn(true);

        var answer = queueApplicationService.joinQueue(providerId, clientId, null, null, null, 2);

        ActivityEvent event = recorded(ActivityName.QUEUE_JOINED).getFirst();
        assertThat(event.userId()).isEqualTo(clientId);
        assertThat(event.visitId()).hasToString(answer.memberId());
        assertThat(event.props()).containsEntry("ahead", 1).containsEntry("partySize", 2)
                .containsEntry("fromWaitlist", true)
                .containsEntry("promisedMin", answer.estimate().minMinutes())
                .containsEntry("promisedMax", answer.estimate().maxMinutes());
        assertThat(recorded(ActivityName.QUEUE_STATE)).singleElement()
                .satisfies(state -> assertThat(state.props()).containsEntry("waiting", 2).containsEntry("serving", 0));
    }

    @Test
    @DisplayName("Every way out of the queue has its own reason")
    void reasonsForLeaving() {
        UUID deleted = UUID.randomUUID();
        UUID absent = UUID.randomUUID();
        UUID forgotten = UUID.randomUUID();
        var queue = lockedQueue(clientId, deleted, absent, forgotten);
        UUID absentMember = queue.findMemberByClient(absent).orElseThrow().getId();

        queueApplicationService.leaveQueue(providerId, clientId);
        queueApplicationService.leaveQueue(providerId, deleted, LeaveReason.ACCOUNT_DELETED);
        queueApplicationService.markNoShow(providerId, absentMember);
        queueApplicationService.cancelMembersOlderThan(providerId, Instant.now().plusSeconds(1));

        assertThat(recorded(ActivityName.QUEUE_ENDED_EARLY)).extracting(event -> event.props().get("reason"))
                .containsExactly("LEFT", "ACCOUNT_DELETED", "NO_SHOW", "ABANDONED");
    }

    @Test
    @DisplayName("Clients left in a closed queue were not forgotten")
    void closedQueueIsAReasonOfItsOwn() {
        lockedQueue(clientId);

        queueApplicationService.closeQueue(providerId);
        queueApplicationService.cancelMembersOlderThan(providerId, Instant.now().plusSeconds(1));

        assertThat(recorded(ActivityName.QUEUE_CLOSED).getFirst().props()).containsEntry("waiting", 1);
        assertThat(recorded(ActivityName.QUEUE_ENDED_EARLY).getFirst().props()).containsEntry("reason", "CLOSED");
    }

    @Test
    @DisplayName("Next records the end of one visit and the start of the other")
    void nextIsRecorded() {
        lockedQueue(clientId, UUID.randomUUID());

        queueApplicationService.advanceQueue(providerId);
        queueApplicationService.advanceQueue(providerId);
        queueApplicationService.advanceQueue(providerId);

        assertThat(recorded(ActivityName.QUEUE_TURN_STARTED)).hasSize(2)
                .allSatisfy(event -> assertThat(event.props()).containsKey("waitedMinutes"));
        assertThat(recorded(ActivityName.QUEUE_COMPLETED)).extracting(event -> event.props().get("nextStarted"))
                .containsExactly(true, false);
        assertThat(recorded(ActivityName.QUEUE_STATE)).hasSize(3);
    }

    @Test
    @DisplayName("Pausing twice is recorded once, and opening is not resuming")
    void statusChangesAreRecorded() {
        var queue = lockedQueue();
        when(queueRepository.lockOrCreate(providerId)).thenReturn(queue);

        queueApplicationService.pauseQueue(providerId);
        queueApplicationService.pauseQueue(providerId);
        queueApplicationService.resumeQueue(providerId);
        queueApplicationService.closeQueue(providerId);
        queueApplicationService.resumeQueue(providerId);

        assertThat(recorded(ActivityName.QUEUE_PAUSED)).hasSize(1);
        assertThat(recorded(ActivityName.QUEUE_RESUMED)).hasSize(1);
        assertThat(recorded(ActivityName.QUEUE_OPENED)).hasSize(1);
    }

    @Test
    @DisplayName("A refused client is recorded although the change is rolled back")
    void refusalIsRecordedAnyway() {
        when(businessHoursPort.isOpenNow(providerId)).thenReturn(false);

        assertThatThrownBy(() -> queueApplicationService.joinQueue(providerId, clientId, null, null, null, 1))
                .isInstanceOf(ValidationException.class);

        verify(activity).recordAnyway(argThat(event -> event.name() == ActivityName.QUEUE_JOIN_REFUSED
                && "OUTSIDE_HOURS".equals(event.props().get("reason"))));
    }
}
