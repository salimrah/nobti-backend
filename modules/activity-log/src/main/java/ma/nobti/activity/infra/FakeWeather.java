package ma.nobti.activity.infra;

import ma.nobti.activity.domain.Area;
import ma.nobti.activity.domain.WeatherSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

/** Invented weather for development and tests. */
@Component
@ConditionalOnProperty(name = "activity.weather", havingValue = "fake")
public class FakeWeather implements WeatherSource {

    @Override
    public List<WeatherHour> hours(Area area, Instant from, Instant to) {
        return Stream.iterate(from, hour -> hour.isBefore(to), hour -> hour.plus(Duration.ofHours(1)))
                .map(hour -> new WeatherHour(hour, 18.0, 0.0)).toList();
    }
}
