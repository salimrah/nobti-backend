package ma.nobti.queue.domain.port.service;

import ma.nobti.queue.domain.model.QueueAnalyticsSnapshot;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface QueueAnalyticsSnapshotRepository {

    /** Writes the totals of a day, replacing earlier ones. */
    void saveTotals(UUID providerId, LocalDate date, int served, double avgWait, double avgDuration, int peakHour);

    List<QueueAnalyticsSnapshot> findByProviderIdAndDateBetweenOrderByDate(UUID providerId, LocalDate start, LocalDate end);

    List<QueueAnalyticsSnapshot> findByProviderIdOrderByDateDesc(UUID providerId);
}
