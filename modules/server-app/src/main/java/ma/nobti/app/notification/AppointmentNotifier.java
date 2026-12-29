package ma.nobti.app.notification;

import lombok.RequiredArgsConstructor;
import ma.nobti.booking.domain.event.AppointmentChangedEvent;
import ma.nobti.notification.domain.port.NotificationPort;
import ma.nobti.shared.infra.event.task.EventTaskHandler;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Tells one side of an appointment what the other side did, and reminds the client. */
@Component
@RequiredArgsConstructor
public class AppointmentNotifier implements EventTaskHandler<AppointmentChangedEvent> {

    // Digits only, so they read the same in every language.
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final NotificationPort notifications;

    @Override
    public String name() {
        return "appointment-notification";
    }

    @Override
    public List<Class<? extends AppointmentChangedEvent>> types() {
        return List.of(AppointmentChangedEvent.class);
    }

    @Override
    public void handle(AppointmentChangedEvent event) {
        var one = event.details();
        ZonedDateTime start = one.startTime().atZone(ZoneId.of(one.timeZone()));
        String when = DATE.format(start) + ", " + TIME.format(start);
        String business = one.providerName();
        switch (event.change()) {
            case BOOKED -> tellOwner(event, "booked", "New appointment", when + who(one));
            case CANCELLED_BY_CLIENT -> tellOwner(event, "cancelled_by_client", "Appointment cancelled", when + who(one));
            case CANCELLED_BY_PROVIDER -> send(event, one.clientId(), "cancelled", "Appointment cancelled",
                    business + " cancelled your appointment on " + DATE.format(start) + " at " + TIME.format(start) + ".",
                    Map.of());
            case DAY_REMINDER, SOON_REMINDER -> send(event, one.clientId(), "reminder", "Your appointment",
                    business + ": " + when + ".", Map.of());
        }
    }

    private void tellOwner(AppointmentChangedEvent event, String type, String title, String body) {
        var one = event.details();
        // Owners also book at their own business.
        if (one.ownerId() == null || one.ownerId().equals(one.clientId())) {
            return;
        }
        // The purge of an account finds the messages with the client's name by this id.
        Map<String, Object> client = new HashMap<>(Map.of("clientId", one.clientId().toString(), "who", who(one)));
        if (one.clientName() != null) {
            client.put("clientName", one.clientName());
        }
        send(event, one.ownerId(), type, title, body, client);
    }

    /** Such as " · Amine Tazi · Haircut", or nothing. */
    private static String who(AppointmentChangedEvent.Details one) {
        return Stream.of(one.clientName(), one.serviceName()).filter(Objects::nonNull)
                .map(part -> " · " + part).collect(Collectors.joining());
    }

    private void send(AppointmentChangedEvent event, UUID userId, String type, String title, String body,
                      Map<String, Object> more) {
        var one = event.details();
        ZonedDateTime start = one.startTime().atZone(ZoneId.of(one.timeZone()));
        Map<String, Object> data = new HashMap<>(more);
        data.putAll(Map.of(
                "type", "appointment_" + type,
                "appointmentId", one.appointmentId().toString(),
                "providerId", one.providerId().toString(),
                "providerName", one.providerName(),
                "startTime", one.startTime().toString(),
                "timeZone", one.timeZone(),
                "date", DATE.format(start),
                "time", TIME.format(start)));
        notifications.send(new NotificationPort.Command(
                userId,
                // The type also chooses the text in notification_template.
                "appointment." + type,
                NotificationPort.Category.TRANSACTIONAL,
                2,
                title,
                body,
                data,
                "appointment." + event.change().name().toLowerCase() + ":" + one.appointmentId(),
                null,
                Set.of(NotificationPort.Channel.PUSH),
                null,
                null));
    }
}
