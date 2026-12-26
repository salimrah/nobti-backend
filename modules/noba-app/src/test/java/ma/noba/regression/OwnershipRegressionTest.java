package ma.noba.regression;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** A signed-in user must not be able to change or read another provider's data. */
class OwnershipRegressionTest extends RegressionTestSupport {

    private static final String PR = "Enabled in PR 1.8 — P0-05";

    private TestProvider owner;
    private TestUser stranger;

    @BeforeEach
    void setUp() {
        owner = newProvider();
        // A provider too, so requests fail on ownership and not on a missing provider profile.
        stranger = newProvider().owner();
    }

    private String createAsOwner(String path, Map<String, ?> body) {
        return created(call("POST", path, owner.token(), body)).text("id");
    }

    private void assertDenied(Response response) {
        assertThat(response.status()).as(response.toString()).isIn(403, 404);
    }

    @Test
    @Disabled(PR)
    void employee() {
        String id = createAsOwner("/api/v1/providers/self/employees", Map.of("name", "Original", "role", "Barber"));

        assertDenied(call("PUT", "/api/v1/providers/self/employees/" + id, stranger.token(),
                Map.of("name", "Changed", "role", "Barber")));
        assertDenied(call("DELETE", "/api/v1/providers/self/employees/" + id, stranger.token(), null));
    }

    @Test
    @Disabled(PR)
    void location() {
        String id = createAsOwner("/api/v1/providers/self/locations", Map.of("name", "Main", "address", "1 Test St"));

        assertDenied(call("DELETE", "/api/v1/providers/self/locations/" + id, stranger.token(), null));
        assertThat(jdbc.queryForObject("select is_active from provider_location where id = ?::uuid",
                Boolean.class, id)).isTrue();
    }

    @Test
    @Disabled(PR)
    void announcement() {
        String id = createAsOwner("/api/v1/providers/self/announcements", Map.of("title", "t", "message", "m"));

        assertDenied(call("DELETE", "/api/v1/providers/self/announcements/" + id, stranger.token(), null));
    }

    @Test
    @Disabled(PR)
    void providerMedia() {
        String id = createAsOwner("/api/v1/providers/self/media", Map.of("url", "https://example.com/a.jpg"));

        assertDenied(call("PUT", "/api/v1/providers/self/media/" + id + "/order", stranger.token(),
                Map.of("mediaOrder", 5)));
        assertDenied(call("DELETE", "/api/v1/providers/self/media/" + id, stranger.token(), null));
    }

    @Test
    @Disabled(PR)
    void reviewMedia() {
        TestUser reviewer = newUser();
        created(call("POST", "/api/v1/providers/" + owner.id() + "/ratings?value=5", reviewer.token(), null));
        String reviewId = jdbc.queryForObject(
                "select id::text from provider_rating where provider_id = ?", String.class, owner.id());

        assertDenied(call("POST", "/api/v1/reviews/" + reviewId + "/media", stranger.token(),
                Map.of("url", "https://example.com/a.jpg")));

        String mediaId = created(call("POST", "/api/v1/reviews/" + reviewId + "/media", reviewer.token(),
                Map.of("url", "https://example.com/b.jpg"))).text("id");
        assertDenied(call("DELETE", "/api/v1/media/" + mediaId, stranger.token(), null));
    }

    @Test
    @Disabled(PR)
    void networkPartner() {
        createAsOwner("/api/v1/providers/self/network",
                Map.of("partnerId", newProvider().id().toString(), "partnerName", "Partner"));
        // The path takes the partner entry's id or the partner's id; neither may work for a stranger.
        var row = jdbc.queryForMap("select id, partner_id from provider_network where provider_id = ?", owner.id());

        call("DELETE", "/api/v1/providers/self/network/" + row.get("id"), stranger.token(), null);
        call("DELETE", "/api/v1/providers/self/network/" + row.get("partner_id"), stranger.token(), null);

        assertThat(count("select count(*) from provider_network where provider_id = ?", owner.id())).isOne();
    }

    @Test
    @Disabled(PR)
    void questionCannotBeAnsweredByAStranger() {
        String id = created(call("POST", "/api/v1/providers/" + owner.id() + "/questions", newUser().token(),
                Map.of("question", "Are you open?"))).text("id");

        assertDenied(call("POST", "/api/v1/questions/" + id + "/answer", stranger.token(),
                Map.of("answer", "Closed forever")));
    }

    @Test
    @Disabled(PR)
    void badgesAreAdminOnly() {
        assertDenied(call("POST", "/api/v1/badges/award?providerId=" + owner.id() + "&badgeType=VERIFIED",
                stranger.token(), null));
    }

    @Test
    @Disabled(PR)
    void webhookSubscriptionsAreNotOpenToUsers() {
        assertDenied(call("POST", "/api/v1/webhooks", stranger.token(),
                Map.of("url", "https://example.com/hook", "eventType", "queue.joined", "secret", "s")));
        assertDenied(call("GET", "/api/v1/webhooks", stranger.token(), null));
    }

    @Test
    @Disabled("Enabled in PR 2.6 — P1-09")
    void privateDocument() {
        String boundary = "XX";
        String body = "--XX\r\nContent-Disposition: form-data; name=\"file\"; filename=\"id.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n%PDF-1.4\n%%EOF\r\n--XX--\r\n";
        String key = created(call("POST", "/api/v1/storage/uploads?kind=documents", owner.token(), body,
                "Content-Type", "multipart/form-data; boundary=" + boundary)).text("key");

        assertDenied(call("GET", "/api/v1/storage/objects/" + key, stranger.token(), null));
    }
}
