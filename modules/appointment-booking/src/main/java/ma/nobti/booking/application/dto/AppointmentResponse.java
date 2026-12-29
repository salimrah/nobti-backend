package ma.nobti.booking.application.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.Instant;

@Data
@AllArgsConstructor
public class AppointmentResponse {
    private String id;
    private String userId;
    /** Only in the answers for the business. */
    private String clientName;
    private String providerId;
    private String providerName;
    private String serviceId;
    private String serviceName;
    private Instant startTime;
    private Instant endTime;
    private String status;
    private String notes;
    private Instant createdAt;
    /** Until when the client can cancel. */
    private Instant cancellableUntil;
}
