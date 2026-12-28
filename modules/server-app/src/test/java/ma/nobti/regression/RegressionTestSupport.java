package ma.nobti.regression;

import java.time.Instant;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ma.nobti.shared.AbstractIntegrationTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;

/**
 * Helpers for the production-readiness regression tests.
 *
 * <p>Each test states the correct behaviour. Tests for bugs that are not fixed yet are
 * {@code @Disabled} with the PR that will enable them, so they document the open work without
 * breaking the build. Remove the annotation in that PR.
 */
abstract class RegressionTestSupport extends AbstractIntegrationTest {

    static final String PASSWORD = "TestPass123!";

    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ObjectMapper JSON = new ObjectMapper();

    @LocalServerPort
    int port;

    record Response(int status, String body) {
        JsonNode json() {
            try {
                return JSON.readTree(body);
            } catch (IOException e) {
                throw new AssertionError("Not JSON: " + this, e);
            }
        }

        String text(String field) {
            JsonNode value = json().get(field);
            if (value == null) {
                throw new AssertionError("No '" + field + "' in " + this);
            }
            return value.asText();
        }

        boolean isSuccess() {
            return status / 100 == 2;
        }
    }

    record TestUser(UUID id, String email, String token, String refreshToken) {}

    /** Sends a request. {@code headers} is a flat list of names and values. */
    Response call(String method, String path, String token, Object body, String... headers) {
        try {
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
            if (token != null) {
                request.header("Authorization", "Bearer " + token);
            }
            if (body != null && headers.length == 0) {
                request.header("Content-Type", "application/json");
            }
            for (int i = 0; i < headers.length; i += 2) {
                request.header(headers[i], headers[i + 1]);
            }
            String payload = body == null ? "" : body instanceof String s ? s : JSON.writeValueAsString(body);
            var response = HTTP.send(
                    request.method(method, HttpRequest.BodyPublishers.ofString(payload)).build(),
                    HttpResponse.BodyHandlers.ofString());
            return new Response(response.statusCode(), response.body());
        } catch (IOException e) {
            throw new IllegalStateException(method + " " + path, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    Response created(Response response) {
        if (!response.isSuccess()) {
            throw new AssertionError("Test setup failed: " + response);
        }
        return response;
    }

    TestUser newUser() {
        String email = "reg-" + UUID.randomUUID() + "@example.com";
        UUID id = UUID.fromString(created(call("POST", "/api/v1/auth/signup", null,
                Map.of("email", email, "password", PASSWORD, "firstName", "Test", "lastName", "User")))
                .text("userId"));
        verifyEmail(id);
        return login(id, email);
    }

    TestUser login(UUID id, String email) {
        Response login = created(tryLogin(email, PASSWORD));
        return new TestUser(id, email, login.text("accessToken"), login.text("refreshToken"));
    }

    Response tryLogin(String email, String password) {
        return call("POST", "/api/v1/auth/login", null, Map.of("email", email, "password", password));
    }

    int profileStatus(String token) {
        return call("GET", "/api/v1/users/me", token, null).status();
    }

    Response refresh(String refreshToken) {
        return call("POST", "/api/v1/auth/token/refresh", null, Map.of("refreshToken", refreshToken));
    }

    record TestProvider(UUID id, TestUser owner) {
        String token() {
            return owner.token();
        }
    }

    /** An active provider that is open all week. */
    TestProvider newProvider() {
        TestUser user = newUser();
        UUID id = UUID.fromString(created(call("POST", "/api/v1/providers/self", user.token(),
                Map.of("name", "Provider " + user.id(), "category", "Hair"))).text("id"));
        jdbc.update("update provider set status = 'ACTIVE' where id = ?", id);
        // Log in again: the PROVIDER role is granted when the profile is created.
        TestUser owner = login(user.id(), user.email());
        List<Map<String, Object>> days = new ArrayList<>();
        for (int day = 1; day <= 7; day++) {
            days.add(Map.of("dayOfWeek", day, "opensAt", "00:00:00", "closesAt", "23:59:59", "closed", false));
        }
        created(call("PUT", "/api/v1/providers/self/hours", owner.token(), Map.of("days", days)));
        return new TestProvider(id, owner);
    }

    UUID newService(TestProvider provider, int price) {
        return UUID.fromString(created(call("POST", "/api/v1/providers/self/services", provider.token(),
                Map.of("name", "Cut", "duration", "PT30M", "price", price, "category", "Hair"))).text("id"));
    }

    Response join(TestProvider provider, TestUser client) {
        return call("POST", "/api/v1/queues/providers/" + provider.id() + "/join", client.token(), null);
    }

    int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    /** Runs {@code n} calls at the same moment and returns every result. */
    static <T> List<T> inParallel(int n, IntFunction<T> action) {
        try (var executor = Executors.newFixedThreadPool(n)) {
            var start = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                int index = i;
                futures.add(executor.submit(() -> {
                    start.await();
                    return action.apply(index);
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Waits for background work. */
    static void eventually(Runnable assertion) {
        Instant end = Instant.now().plusSeconds(20);
        while (true) {
            try {
                assertion.run();
                return;
            } catch (AssertionError e) {
                if (Instant.now().isAfter(end)) {
                    throw e;
                }
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }
}
