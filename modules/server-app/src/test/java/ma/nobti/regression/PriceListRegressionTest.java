package ma.nobti.regression;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** With the fake model. */
class PriceListRegressionTest extends RegressionTestSupport {

    private static final String ASSIST = "/api/v1/providers/self/assist";

    private HttpResponse<String> send(TestProvider salon) throws Exception {
        ByteArrayOutputStream photo = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "jpg", photo);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--x\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(photo.toByteArray());
        body.write("\r\n--x--\r\n".getBytes(StandardCharsets.UTF_8));
        try (HttpClient http = HttpClient.newHttpClient()) {
            return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + ASSIST + "/price-list"))
                    .header("Authorization", "Bearer " + salon.token())
                    .header("Content-Type", "multipart/form-data; boundary=x")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }

    @Test
    void aPhotoGivesServicesAndSavesNone() throws Exception {
        TestProvider salon = newProvider();
        int before = count("select count(*) from provider_service where provider_id = ?", salon.id());
        assertThat(call("GET", ASSIST, salon.token(), null).json().get("priceList").asBoolean()).isTrue();

        HttpResponse<String> answer = send(salon);

        assertThat(answer.statusCode()).as(answer.body()).isEqualTo(200);
        assertThat(answer.body()).contains("Coupe homme");
        assertThat(count("select count(*) from provider_service where provider_id = ?", salon.id())).isEqualTo(before);
        String id = answer.body().replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
        created(call("PUT", ASSIST + "/price-list/" + id + "/result", salon.token(),
                Map.of("action", "EDITED", "editShare", 0.5)));
        assertThat(count("select count(*) from activity.ai_call where provider_id = ? and result = 'OK' "
                + "and cost_usd = 0.004 and user_action = 'EDITED' and edit_share = 0.5", salon.id())).isOne();
    }

    @Test
    void atTheLimitTheAnswerIsClear() throws Exception {
        TestProvider salon = newProvider();
        jdbc.update("insert into activity.ai_call (id, feature, model, prompt_version, provider_id, cost_usd) "
                + "values (gen_random_uuid(), 'PRICE_LIST', 'fake', '1', ?, 1)", salon.id());

        assertThat(call("GET", ASSIST, salon.token(), null).json().get("priceList").asBoolean()).isFalse();
        assertThat(send(salon).body()).contains("AI_001");
    }
}
