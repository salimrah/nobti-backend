package ma.nobti.activity.infra;

import com.fasterxml.jackson.databind.ObjectMapper;
import ma.nobti.activity.domain.BusinessContextPort;
import ma.nobti.activity.domain.BusinessContextPort.BusinessContext;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ActivityEventStoreTest {

    private final BusinessContextPort businesses = mock(BusinessContextPort.class);
    private final ActivityEventStore store = new ActivityEventStore(mock(JdbcTemplate.class), businesses, new ObjectMapper(),
            mock(VisitStore.class), mock(Subjects.class), mock(RefusedEvents.class));
    private final ActivityEvent joined = ActivityEvent.of(ActivityName.QUEUE_JOINED, UUID.randomUUID(),
            UUID.randomUUID(), null)
            .with("serviceId", "s").with("staffId", "e").with("ahead", 2);

    private void business(String category) {
        when(businesses.at(any(), any())).thenReturn(
                new BusinessContext(category, ZoneId.of("Africa/Casablanca"), 3, 45, null));
    }

    @Test
    void addsTheSituationOfTheBusiness() {
        business("Barber");

        assertThat(store.propsOf(joined)).containsEntry("staff", 3).containsEntry("minutesSinceOpen", 45)
                .containsEntry("serviceId", "s").doesNotContainKey("minutesToClose");
    }

    @Test
    void addsOnlyFieldsOfTheEvent() {
        business("Barber");

        assertThat(store.propsOf(ActivityEvent.of(ActivityName.QUEUE_PAUSED, UUID.randomUUID(), null, null))).isEmpty();
    }

    @Test
    void neverSaysWhatSomebodyWentToTheDoctorFor() {
        business("Doctor");

        assertThat(store.propsOf(joined)).doesNotContainKeys("serviceId", "staffId").containsEntry("ahead", 2);
    }
}
