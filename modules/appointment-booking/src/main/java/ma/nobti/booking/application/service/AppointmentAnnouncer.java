package ma.nobti.booking.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.booking.domain.event.AppointmentChangedEvent;
import ma.nobti.booking.domain.event.AppointmentChangedEvent.Change;
import ma.nobti.booking.domain.model.Appointment;
import ma.nobti.booking.domain.port.service.AppointmentNamesPort;
import ma.nobti.booking.domain.port.service.BookingClientNamesPort;
import ma.nobti.booking.domain.port.service.ProviderBookingPolicyPort;
import ma.nobti.payment.domain.port.ProviderLookupPort;
import ma.nobti.shared.domain.event.EventBus;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Publishes what happened to appointments, with everything that a message about it needs. */
@Component
@RequiredArgsConstructor
public class AppointmentAnnouncer {

    private final AppointmentNamesPort names;
    private final BookingClientNamesPort clients;
    private final ProviderBookingPolicyPort bookingPolicy;
    private final ProviderLookupPort providers;
    private final EventBus eventBus;

    public void announce(Change change, List<Appointment> appointments) {
        if (appointments.isEmpty()) {
            return;
        }
        Map<UUID, String> clientNames = clients.clientNames(ids(appointments, Appointment::getUserId));
        Map<UUID, String> providerNames = names.providerNames(ids(appointments, Appointment::getProviderId));
        Map<UUID, String> serviceNames = names.serviceNames(ids(appointments, Appointment::getServiceId));
        for (Appointment one : appointments) {
            UUID providerId = one.getProviderId();
            eventBus.publish(new AppointmentChangedEvent(change, new AppointmentChangedEvent.Details(
                    one.getId(), one.getUserId(), clientNames.get(one.getUserId()),
                    providerId, providers.findUserIdByProviderId(providerId).orElse(null),
                    providerNames.getOrDefault(providerId, ""),
                    one.getServiceId() == null ? null : serviceNames.get(one.getServiceId()),
                    one.getStartTime(), bookingPolicy.policy(providerId).zone().getId())));
        }
    }

    private static Set<UUID> ids(List<Appointment> appointments, Function<Appointment, UUID> id) {
        return appointments.stream().map(id).filter(Objects::nonNull).collect(Collectors.toSet());
    }
}
