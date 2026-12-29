package ma.nobti.app.notification;

import lombok.RequiredArgsConstructor;
import ma.nobti.booking.domain.event.AppointmentCancelledByProviderEvent;
import ma.nobti.notification.domain.port.NotificationPort;
import ma.nobti.shared.infra.event.task.EventTaskHandler;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Tells the client that the business cancelled the appointment. */
@Component
@RequiredArgsConstructor
public class AppointmentCancelledNotifier implements EventTaskHandler<AppointmentCancelledByProviderEvent> {

    // Digits only, so they read the same in every language.
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final NotificationPort notifications;

    @Override
    public String name() {
        return "appointment-cancelled-notification";
    }

    @Override
    public List<Class<? extends AppointmentCancelledByProviderEvent>> types() {
        return List.of(AppointmentCancelledByProviderEvent.class);
    }

    @Override
    public void handle(AppointmentCancelledByProviderEvent event) {
        ZonedDateTime start = event.startTime().atZone(ZoneId.of(event.timeZone()));
        String date = DATE.format(start);
        String time = TIME.format(start);
        notifications.send(new NotificationPort.Command(
                event.clientId(),
                "appointment.cancelled",
                NotificationPort.Category.TRANSACTIONAL,
                2,
                "Appointment cancelled",
                event.providerName() + " cancelled your appointment on " + date + " at " + time + ".",
                Map.of("type", "appointment_cancelled",
                        "appointmentId", event.appointmentId().toString(),
                        "providerId", event.providerId().toString(),
                        "providerName", event.providerName(),
                        "startTime", event.startTime().toString(),
                        "timeZone", event.timeZone(),
                        "date", date,
                        "time", time),
                "appointment.cancelled:" + event.appointmentId(),
                null,
                Set.of(NotificationPort.Channel.PUSH),
                null,
                null));
    }
}
