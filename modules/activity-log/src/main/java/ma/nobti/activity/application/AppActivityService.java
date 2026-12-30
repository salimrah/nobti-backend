package ma.nobti.activity.application;

import ma.nobti.activity.application.AppActivityRequest.Sent;
import ma.nobti.activity.domain.AppActivityPort;
import ma.nobti.activity.domain.AppEvent;
import ma.nobti.shared.domain.activity.ActivityName;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** What people do in the app, only with their permission. */
@Service
public class AppActivityService {

    /** Codes such as "map" or "33.60,-7.60". Longer or other texts could be something that a person wrote. */
    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9_.,:+-]{1,40}");
    private static final Duration OLDEST = Duration.ofDays(7);
    /** A smaller difference is the time that the request took. */
    private static final Duration WRONG_CLOCK = Duration.ofMinutes(1);

    private final AppActivityPort store;
    private final Clock clock;
    private final boolean enabled;

    public AppActivityService(AppActivityPort store, Clock clock, @Value("${activity.enabled:false}") boolean enabled) {
        this.store = store;
        this.clock = clock;
        this.enabled = enabled;
    }

    @Transactional(readOnly = true)
    public AppPermission permission(UUID userId) {
        return new AppPermission(enabled, enabled ? store.permission(userId).orElse(null) : null);
    }

    @Transactional
    public AppPermission change(UUID userId, boolean granted, String version) {
        if (enabled || !granted) {
            store.savePermission(userId, granted, version);
        }
        return permission(userId);
    }

    @Transactional
    public void save(UUID userId, AppActivityRequest request) {
        if (!enabled || !store.permission(userId).orElse(false)) {
            return;
        }
        Instant now = clock.instant();
        Duration wrong = Duration.between(request.sentAt(), now);
        Duration correction = wrong.abs().compareTo(WRONG_CLOCK) > 0 ? wrong : Duration.ZERO;
        List<AppEvent> accepted = new ArrayList<>();
        for (Sent sent : request.events()) {
            ActivityName name = ActivityName.of(sent.name()).filter(ActivityName::isFromApp).orElse(null);
            Map<String, Object> props = sent.props() == null ? Map.of() : sent.props();
            if (name == null || !name.unknown(props).isEmpty() || !props.values().stream().allMatch(AppActivityService::isCode)) {
                store.countRefused(name == null ? "unknown" : name.code(), 1);
                continue;
            }
            Instant occurredAt = sent.occurredAt().plus(correction);
            if (occurredAt.isAfter(now)) {
                occurredAt = now;
            }
            if (occurredAt.isAfter(now.minus(OLDEST))) {
                accepted.add(new AppEvent(sent.id(), name, occurredAt, sent.sessionId(), sent.providerId(), props));
            }
        }
        store.save(userId, accepted);
    }

    private static boolean isCode(Object value) {
        return value instanceof Number || value instanceof Boolean
                || value instanceof String text && CODE.matcher(text).matches();
    }
}
