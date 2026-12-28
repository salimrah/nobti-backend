package ma.nobti.booking.application.dto;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Data
@AllArgsConstructor
public class AvailableSlotsResponse {
    private LocalDate date;
    private int dayOfWeek;
    private String timeZone;
    private List<TimeSlot> slots;

    @Data
    @AllArgsConstructor
    public static class TimeSlot {
        private LocalTime startTime;
        private LocalTime endTime;
        private boolean available;
        /** The exact moments; local times alone are ambiguous on a phone in another zone. */
        private Instant startsAt;
        private Instant endsAt;
    }
}
