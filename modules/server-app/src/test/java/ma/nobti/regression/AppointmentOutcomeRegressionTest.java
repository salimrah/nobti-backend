package ma.nobti.regression;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AppointmentOutcomeRegressionTest extends RegressionTestSupport {

    private static final String PATH = "/api/v1/providers/self/appointments/";

    private UUID ended(TestProvider salon, TestUser client, String ago) {
        return jdbc.queryForObject("insert into appointment(user_id, provider_id, start_time, end_time, status) values "
                + "(?, ?, now() - ?::interval - interval '30 minutes', now() - ?::interval, 'CONFIRMED') returning id",
                UUID.class, client.id(), salon.id(), ago, ago);
    }

    @Test
    void theOwnerIsAskedAndAnswers() {
        TestProvider salon = newProvider();
        TestUser client = newUser();
        UUID recent = ended(salon, client, "2 hours");
        ended(salon, client, "4 days");

        Response unanswered = call("GET", PATH + "unanswered", salon.token(), null);
        assertThat(unanswered.json()).hasSize(1);
        assertThat(unanswered.json().get(0).get("id").asText()).isEqualTo(recent.toString());

        Map<String, Object> answers = Map.of("answers", List.of(Map.of("appointmentId", recent, "came", false)));
        assertThat(call("PUT", PATH + "outcomes", newProvider().token(), answers).status()).isEqualTo(403);
        created(call("PUT", PATH + "outcomes", salon.token(), answers));

        assertThat(jdbc.queryForObject("select status from appointment where id = ?", String.class, recent))
                .isEqualTo("NO_SHOW");
        assertThat(call("GET", PATH + "unanswered", salon.token(), null).json()).isEmpty();
        assertThat(call("PUT", PATH + "outcomes", salon.token(), Map.of("answers", List.of())).status()).isEqualTo(400);
    }
}
