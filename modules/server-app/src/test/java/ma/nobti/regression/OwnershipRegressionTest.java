package ma.nobti.regression;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** A signed-in user must not be able to change or read another provider's data. */
class OwnershipRegressionTest extends RegressionTestSupport {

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

    private void assertAllowed(Response response) {
        assertThat(response.status()).as(response.toString()).isBetween(200, 299);
    }

    @Test
    void employee() {
        String id = createAsOwner("/api/v1/providers/self/employees", Map.of("name", "Original", "role", "Barber"));

        assertDenied(call("PUT", "/api/v1/providers/self/employees/" + id, stranger.token(),
                Map.of("name", "Changed", "role", "Barber")));
        assertDenied(call("DELETE", "/api/v1/providers/self/employees/" + id, stranger.token(), null));

        String ownLocation = createAsOwner("/api/v1/providers/self/locations", Map.of("name", "A", "address", "1 St"));
        String otherLocation = created(call("POST", "/api/v1/providers/self/locations", stranger.token(),
                Map.of("name", "B", "address", "2 St"))).text("id");
        String path = "/api/v1/providers/self/employees/" + id + "/location";
        assertDenied(call("PUT", path, stranger.token(), Map.of("locationId", otherLocation)));
        assertDenied(call("PUT", path, owner.token(), Map.of("locationId", otherLocation)));
        assertAllowed(call("PUT", path, owner.token(), Map.of("locationId", ownLocation)));
        assertDenied(call("DELETE", path, stranger.token(), null));
        assertAllowed(call("DELETE", "/api/v1/providers/self/employees/" + id, owner.token(), null));
    }

    @Test
    void location() {
        String id = createAsOwner("/api/v1/providers/self/locations", Map.of("name", "Main", "address", "1 Test St"));

        assertDenied(call("PUT", "/api/v1/providers/self/locations/" + id, stranger.token(),
                Map.of("name", "Changed", "address", "2 Test St")));
        assertDenied(call("DELETE", "/api/v1/providers/self/locations/" + id, stranger.token(), null));
        assertDenied(call("POST", "/api/v1/providers/self/locations/" + id + "/activate", stranger.token(), null));
        assertThat(jdbc.queryForObject("select is_active from provider_location where id = ?::uuid",
                Boolean.class, id)).isTrue();
        assertAllowed(call("DELETE", "/api/v1/providers/self/locations/" + id, owner.token(), null));
    }

    @Test
    void announcement() {
        String id = createAsOwner("/api/v1/providers/self/announcements", Map.of("title", "t", "message", "m"));

        assertDenied(call("DELETE", "/api/v1/providers/self/announcements/" + id, stranger.token(), null));
        assertAllowed(call("DELETE", "/api/v1/providers/self/announcements/" + id, owner.token(), null));
    }

    @Test
    void providerMedia() {
        String id = createAsOwner("/api/v1/providers/self/media", Map.of("url", "https://example.com/a.jpg"));

        assertDenied(call("PUT", "/api/v1/providers/self/media/" + id + "/order", stranger.token(),
                Map.of("mediaOrder", 5)));
        assertDenied(call("DELETE", "/api/v1/providers/self/media/" + id, stranger.token(), null));
        assertAllowed(call("DELETE", "/api/v1/providers/self/media/" + id, owner.token(), null));
    }

    @Test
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
        assertAllowed(call("DELETE", "/api/v1/media/" + mediaId, reviewer.token(), null));
    }

    @Test
    void networkPartner() {
        createAsOwner("/api/v1/providers/self/network",
                Map.of("partnerId", newProvider().id().toString(), "partnerName", "Partner"));
        // The path takes the partner entry's id or the partner's id; neither may work for a stranger.
        var row = jdbc.queryForMap("select id, partner_id from provider_network where provider_id = ?", owner.id());

        call("DELETE", "/api/v1/providers/self/network/" + row.get("id"), stranger.token(), null);
        call("DELETE", "/api/v1/providers/self/network/" + row.get("partner_id"), stranger.token(), null);

        assertThat(count("select count(*) from provider_network where provider_id = ?", owner.id())).isOne();
        assertAllowed(call("DELETE", "/api/v1/providers/self/network/" + row.get("id"), owner.token(), null));
    }

    @Test
    void questionCannotBeAnsweredByAStranger() {
        String id = created(call("POST", "/api/v1/providers/" + owner.id() + "/questions", newUser().token(),
                Map.of("question", "Are you open?"))).text("id");

        assertDenied(call("POST", "/api/v1/questions/" + id + "/answer", stranger.token(),
                Map.of("answer", "Closed forever")));
        assertAllowed(call("POST", "/api/v1/questions/" + id + "/answer", owner.token(), Map.of("answer", "Yes")));
    }

    @Test
    void badgesAreAdminOnly() {
        assertDenied(call("POST", "/api/v1/badges/award?providerId=" + owner.id() + "&badgeType=VERIFIED",
                stranger.token(), null));
        assertDenied(call("DELETE", "/api/v1/badges/" + java.util.UUID.randomUUID(), stranger.token(), null));
    }

    @Test
    void webhookSubscriptionsAreGone() {
        assertDenied(call("POST", "/api/v1/webhooks", stranger.token(),
                Map.of("url", "https://example.com/hook", "eventType", "queue.joined", "secret", "s")));
        assertDenied(call("GET", "/api/v1/webhooks", stranger.token(), null));
    }

    @Test
    void privateDocument() {
        String key = created(upload("%PDF-1.4\n%%EOF")).text("key");
        String id = created(submitDocument(owner.token(), key)).text("id");

        assertDenied(call("GET", "/api/v1/storage/objects/" + key, stranger.token(), null));
        assertDenied(call("GET", "/api/v1/providers/documents/" + id + "/file", stranger.token(), null));
        assertThat(submitDocument(stranger.token(), key).status()).as("claiming a leaked key").isEqualTo(409);

        assertAllowed(call("GET", "/api/v1/providers/documents/" + id + "/file", owner.token(), null));
        assertThat(jdbc.queryForObject("select content_type from provider_document where id = ?::uuid",
                String.class, id)).as("read from the file, not from the request").isEqualTo("application/pdf");

        assertAllowed(call("DELETE", "/api/v1/providers/self/documents/" + id, owner.token(), null));
        assertThat(submitDocument(stranger.token(), key).status()).as("the file is gone too").isEqualTo(400);
    }

    @Test
    void uploadsAreCheckedByContent() {
        assertThat(upload("<script>alert(1)</script>").status()).isEqualTo(400);
    }

    /** Always declares a PDF. */
    private Response upload(String content) {
        String body = "--XX\r\nContent-Disposition: form-data; name=\"file\"; filename=\"id.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n" + content + "\r\n--XX--\r\n";
        return call("POST", "/api/v1/storage/uploads?kind=documents", owner.token(), body,
                "Content-Type", "multipart/form-data; boundary=XX");
    }

    private Response submitDocument(String token, String key) {
        return call("POST", "/api/v1/providers/self/documents", token,
                Map.of("type", "ID_CARD", "objectKey", key, "fileName", "id.pdf",
                        "contentType", "text/html", "sizeBytes", 1));
    }
}
