package ma.nobti.activity.domain;

import java.time.Instant;
import java.util.List;

/** A weather service. None is chosen yet; without one the table stays empty. */
public interface WeatherSource {

    record WeatherHour(Instant start, Double temperature, Double rainMm) {}

    List<WeatherHour> hours(Area area, Instant from, Instant to);
}
