package ma.nobti.activity.domain;

import ma.nobti.shared.domain.activity.ActivityName;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * One visit in one row, worked out from all of its events, so it does not matter in which order they arrive.
 *
 * @param knownAt   when the client joined or booked. What was true then is all that a model may use
 * @param startedAt when the client joined, or the time of the appointment
 * @param outcome   null while the visit goes on
 * @param quality   OK, or why the row should not be used for training
 */
public record Visit(UUID id, String kind, UUID providerId, UUID subjectId, String category, UUID serviceId,
                    Instant knownAt, Instant startedAt, int localWeekday, int localMinuteOfDay,
                    Integer ahead, Integer staff, Integer partySize, Integer minutesSinceOpen, Integer minutesToClose,
                    Integer leadMinutes, Integer promisedMin, Integer promisedMax, String estimator,
                    String outcome, Double waitedMinutes, Double serviceMinutes, Instant endedAt, String quality) {

    public static final String OK = "OK";

    /** Empty as long as the event is missing with which the visit began. */
    public static Optional<Visit> of(List<RecordedEvent> events, String category, ZoneId zone) {
        List<RecordedEvent> sorted = events.stream().sorted(Comparator.comparing(RecordedEvent::occurredAt)).toList();
        return sorted.stream().filter(Visit::isBeginning).findFirst().map(first -> of(first, sorted, category, zone));
    }

    private static boolean isBeginning(RecordedEvent event) {
        return switch (event.name()) {
            case QUEUE_JOINED, APPOINTMENT_BOOKED -> true;
            default -> false;
        };
    }

    private static Visit of(RecordedEvent first, List<RecordedEvent> events, String category, ZoneId zone) {
        boolean queue = first.name() == ActivityName.QUEUE_JOINED;
        Instant startedAt = queue || first.text("startsAt") == null ? first.occurredAt() : Instant.parse(first.text("startsAt"));
        ZonedDateTime local = startedAt.atZone(zone);

        String outcome = null;
        Instant endedAt = null;
        Double waited = null;
        Double service = null;
        String quality = OK;
        for (RecordedEvent event : events) {
            String result = outcomeOf(event);
            if (result != null) {
                outcome = result;
                endedAt = event.occurredAt();
            }
            switch (event.name()) {
                case QUEUE_TURN_STARTED -> waited = event.number("waitedMinutes");
                case QUEUE_COMPLETED -> {
                    service = event.number("serviceMinutes");
                    // Nobody was waiting, so the button may have been pressed long after the client had gone.
                    quality = event.yes("nextStarted") ? OK : "LAST_IN_LINE";
                }
                case QUEUE_ENDED_EARLY -> {
                    if (event.yes("wasServed")) {
                        quality = "SERVICE_NOT_ENDED";
                    }
                }
                default -> { }
            }
        }
        return new Visit(first.visitId(), queue ? "QUEUE" : "APPOINTMENT", first.providerId(), first.subjectId(),
                category, uuid(first.text("serviceId")), first.occurredAt(), startedAt,
                local.getDayOfWeek().getValue(), local.getHour() * 60 + local.getMinute(),
                first.whole("ahead"), first.whole("staff"), first.whole("partySize"),
                first.whole("minutesSinceOpen"), first.whole("minutesToClose"), first.whole("leadMinutes"),
                first.whole("promisedMin"), first.whole("promisedMax"), first.text("estimator"),
                outcome, waited, service, endedAt, quality);
    }

    private static String outcomeOf(RecordedEvent event) {
        return switch (event.name()) {
            case QUEUE_COMPLETED, APPOINTMENT_COMPLETED -> "COMPLETED";
            case QUEUE_ENDED_EARLY -> event.text("reason");
            case APPOINTMENT_NO_SHOW -> "NO_SHOW";
            case APPOINTMENT_OUTCOME_UNKNOWN -> "UNKNOWN";
            case APPOINTMENT_CANCELLED -> switch (String.valueOf(event.text("by"))) {
                case "CLIENT" -> "CANCELLED_CLIENT";
                case "BUSINESS" -> "CANCELLED_BUSINESS";
                case "BUSINESS_CLOSED" -> "CLOSED";
                default -> "ACCOUNT_DELETED";
            };
            default -> null;
        };
    }

    /** The service of a queue visit is free text for the backend. */
    private static UUID uuid(String text) {
        try {
            return text == null ? null : UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
