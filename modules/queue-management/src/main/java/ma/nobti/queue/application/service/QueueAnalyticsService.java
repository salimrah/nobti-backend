package ma.nobti.queue.application.service;

import java.time.Clock;
import ma.nobti.queue.domain.port.service.BusinessHoursPort;
import java.time.LocalTime;
import java.time.LocalDate;
import ma.nobti.queue.domain.port.service.QueueAnalyticsSnapshotRepository;
import ma.nobti.queue.domain.port.service.QueueMemberRepository;
import ma.nobti.queue.application.dto.QueueAnalyticsResponse;
import ma.nobti.queue.domain.model.Queue;
import ma.nobti.queue.domain.model.QueueMember;
import ma.nobti.queue.domain.model.QueueMemberStatus;
import ma.nobti.queue.domain.port.service.QueueRepository;
import ma.nobti.shared.domain.exception.NotFoundException;
import ma.nobti.shared.domain.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class QueueAnalyticsService {

    private final QueueRepository queueRepository;
    private final QueueMemberRepository memberRepository;
    private final QueueAnalyticsSnapshotRepository snapshotRepository;
    private final BusinessHoursPort businessHours;
    private final Clock clock;

    public QueueAnalyticsService(QueueRepository queueRepository, QueueMemberRepository memberRepository,
                                 QueueAnalyticsSnapshotRepository snapshotRepository,
                                 BusinessHoursPort businessHours, Clock clock) {
        this.businessHours = businessHours;
        this.clock = clock;
        this.snapshotRepository = snapshotRepository;
        this.memberRepository = memberRepository;
        this.queueRepository = queueRepository;
    }

    @Transactional(readOnly = true)
    public QueueAnalyticsResponse getTodayAnalytics(UUID providerId) {
        ZoneId zone = businessHours.zoneOf(providerId);
        return computeAnalytics(providerId, LocalDate.ofInstant(clock.instant(), zone).atStartOfDay(zone).toInstant());
    }

    @Transactional(readOnly = true)
    public QueueAnalyticsResponse getWeekAnalytics(UUID providerId) {
        return computeAnalytics(providerId, clock.instant().minus(7, ChronoUnit.DAYS));
    }

    @Transactional
    public void saveTodaySnapshot(UUID providerId) {
        QueueAnalyticsResponse today = getTodayAnalytics(providerId);
        int peakHour = today.hourlyDistribution().isEmpty() ? 0 : LocalTime.parse(today.peakHour()).getHour();
        snapshotRepository.saveTotals(providerId,
                LocalDate.ofInstant(clock.instant(), businessHours.zoneOf(providerId)), today.customersServedToday(),
                today.avgWaitMinutes(), today.avgServiceDurationMinutes(), peakHour);
    }

    private QueueAnalyticsResponse computeAnalytics(UUID providerId, Instant since) {
        Queue queue = queueRepository.findByProviderId(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.QUEUE_NOT_FOUND, "No queue for provider"));

        List<QueueMember> filteredMembers = memberRepository.findByQueueIdAndCreatedAtAfter(queue.getId(), since);

        List<QueueMember> completed = filteredMembers.stream()
                .filter(m -> m.getStatus() == QueueMemberStatus.COMPLETED)
                .toList();

        int customersServed = completed.size();

        double avgWait = completed.stream()
                .filter(m -> m.waitedMinutes() != null)
                .mapToLong(QueueMember::waitedMinutes)
                .average()
                .orElse(0.0);

        double avgServiceDuration = completed.stream()
                .filter(m -> m.getActualDuration() != null)
                .mapToDouble(m -> m.getActualDuration().toMinutes())
                .average()
                .orElse(0.0);

        int currentLength = queue.getActiveMembers().size();

        Map<String, Integer> hourlyDistribution = buildHourlyDistribution(filteredMembers, businessHours.zoneOf(providerId));
        String peakHour = hourlyDistribution.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("N/A");

        return new QueueAnalyticsResponse(
                customersServed,
                Math.round(avgWait * 100.0) / 100.0,
                Math.round(avgServiceDuration * 100.0) / 100.0,
                currentLength,
                peakHour,
                hourlyDistribution
        );
    }

    private Map<String, Integer> buildHourlyDistribution(List<QueueMember> members, ZoneId zone) {
        Map<String, Integer> distribution = new HashMap<>();
        for (QueueMember member : members) {
            String hour = member.getCreatedAt()
                    .atZone(zone)
                    .toLocalTime()
                    .truncatedTo(ChronoUnit.HOURS)
                    .toString();
            distribution.merge(hour, 1, Integer::sum);
        }
        return distribution;
    }
}
