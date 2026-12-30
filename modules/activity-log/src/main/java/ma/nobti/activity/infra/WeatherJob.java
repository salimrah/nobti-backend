package ma.nobti.activity.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.activity.domain.Area;
import ma.nobti.activity.domain.BusinessContextPort;
import ma.nobti.activity.domain.WeatherSource;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** The weather of the last days where there are businesses. */
@Component
@RequiredArgsConstructor
public class WeatherJob {

    private static final Logger log = LoggerFactory.getLogger(WeatherJob.class);
    /** One failed night is made up for. */
    private static final Duration BACK = Duration.ofDays(3);

    private final JdbcTemplate jdbc;
    private final BusinessContextPort businesses;
    private final ObjectProvider<WeatherSource> source;

    @Scheduled(cron = "0 20 3 * * *")
    @SchedulerLock(name = "activity-weather", lockAtMostFor = "30m", lockAtLeastFor = "1m")
    public void lastDays() {
        source.ifAvailable(weather -> {
            Instant today = Instant.now().truncatedTo(ChronoUnit.DAYS);
            for (Area area : businesses.areas()) {
                try {
                    weather.hours(area, today.minus(BACK), today).forEach(hour -> jdbc.update("""
                            insert into activity.weather_hour (area, hour_start, temperature, rain_mm)
                            values (?, ?, ?, ?) on conflict (area, hour_start) do update
                            set temperature = excluded.temperature, rain_mm = excluded.rain_mm""",
                            area.code(), Timestamp.from(hour.start()), hour.temperature(), hour.rainMm()));
                } catch (RuntimeException e) {
                    log.warn("No weather for {}: {}", area.code(), e.getMessage());
                }
            }
        });
    }
}
