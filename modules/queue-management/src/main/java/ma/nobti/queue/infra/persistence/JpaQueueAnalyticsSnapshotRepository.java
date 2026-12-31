package ma.nobti.queue.infra.persistence;

import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import ma.nobti.queue.domain.model.QueueAnalyticsSnapshot;
import ma.nobti.queue.domain.port.QueueAnalyticsSnapshotRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface JpaQueueAnalyticsSnapshotRepository extends JpaRepository<QueueAnalyticsSnapshot, UUID>, QueueAnalyticsSnapshotRepository {

    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO queue_analytics_snapshot
                (provider_id, date, total_served, avg_wait_time_minutes, avg_service_duration_minutes, peak_hour)
            VALUES (:providerId, :date, :served, :avgWait, :avgDuration, :peakHour)
            ON CONFLICT (provider_id, date) DO UPDATE SET
                total_served = excluded.total_served,
                avg_wait_time_minutes = excluded.avg_wait_time_minutes,
                avg_service_duration_minutes = excluded.avg_service_duration_minutes,
                peak_hour = excluded.peak_hour,
                updated_at = now()""")
    void saveTotals(@Param("providerId") UUID providerId, @Param("date") LocalDate date, @Param("served") int served,
                    @Param("avgWait") double avgWait, @Param("avgDuration") double avgDuration,
                    @Param("peakHour") int peakHour);

    List<QueueAnalyticsSnapshot> findByProviderIdAndDateBetweenOrderByDate(UUID providerId, LocalDate start, LocalDate end);

    List<QueueAnalyticsSnapshot> findByProviderIdOrderByDateDesc(UUID providerId);
}
