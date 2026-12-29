package ma.nobti.regression;

import org.junit.jupiter.api.Test;
import org.springframework.messaging.converter.SimpleMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebSocketRegressionTest extends RegressionTestSupport {

    private StompSession connect(String token) throws Exception {
        return connect(token, new WebSocketHttpHeaders());
    }

    private StompSession connect(String token, WebSocketHttpHeaders handshake) throws Exception {
        var client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new SimpleMessageConverter());
        var headers = new StompHeaders();
        if (token != null) {
            headers.add("Authorization", "Bearer " + token);
        }
        return client.connectAsync("ws://localhost:" + port + "/ws/websocket", handshake, headers,
                new StompSessionHandlerAdapter() {}).get(5, TimeUnit.SECONDS);
    }

    @Test
    void anonymousClientsCannotConnect() {
        assertThatThrownBy(() -> connect(null)).isInstanceOf(Exception.class);
    }

    @Test
    void clientsCannotPublishToQueueTopics() throws Exception {
        TestProvider provider = newProvider();
        String topic = "/topic/queues/" + provider.id();
        var received = new LinkedBlockingQueue<String>();
        StompSession session = connect(provider.token());
        session.subscribe(topic, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return byte[].class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add(new String((byte[]) payload, StandardCharsets.UTF_8));
            }
        });
        Thread.sleep(300); // SUBSCRIBE has no acknowledgement on the simple broker

        // A real event must still arrive, which also proves the subscription works.
        created(join(provider, newUser()));
        assertThat(received.poll(5, TimeUnit.SECONDS)).contains("client.joined").doesNotContain("clientId");
        received.clear();

        connect(newUser().token()).send(topic, "{\"forged\":true}".getBytes(StandardCharsets.UTF_8));

        String next;
        while ((next = received.poll(1, TimeUnit.SECONDS)) != null) {
            assertThat(next).doesNotContain("forged");
        }
    }

    @Test
    void everyoneInTheLineHearsThatItMoved() throws Exception {
        TestProvider provider = newProvider();
        created(join(provider, newUser()));
        TestUser last = newUser();
        String member = created(join(provider, last)).text("memberId");
        var places = new LinkedBlockingQueue<String>();
        StompSession session = connect(last.token());
        session.subscribe("/topic/queues/" + provider.id(), new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return byte[].class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                String text = new String((byte[]) payload, StandardCharsets.UTF_8);
                assertThat(text).doesNotContain("clientId");
                // Asks at once: the change must be saved by now.
                places.add(text + call("GET", "/api/v1/queues/providers/" + provider.id() + "/my-position",
                        last.token(), null).body());
            }
        });
        Thread.sleep(300); // SUBSCRIBE has no acknowledgement on the simple broker

        created(call("PUT", "/api/v1/providers/self/priority-queue?enabled=true", provider.token(), null));
        created(call("PUT", "/api/v1/queues/providers/self/members/" + member + "/priority?priority=URGENT",
                provider.token(), null));
        assertThat(places.poll(5, TimeUnit.SECONDS)).contains("queue.advanced", "\"position\":1");

        created(call("POST", "/api/v1/queues/providers/self/next", provider.token(), null));
        assertThat(places.poll(5, TimeUnit.SECONDS)).contains("queue.advanced", "\"status\":\"ACTIVE\"");
        session.disconnect();
    }

    @Test
    void loggedOutTokensCannotConnect() throws Exception {
        TestUser user = newUser();
        connect(user.token()).disconnect();
        created(call("POST", "/api/v1/auth/logout", user.token(),
                Map.of("accessToken", user.token(), "refreshToken", user.refreshToken())));

        assertThatThrownBy(() -> connect(user.token())).isInstanceOf(Exception.class);
    }

    @Test
    void otherWebsitesCannotConnect() {
        String token = newUser().token();
        var handshake = new WebSocketHttpHeaders();
        handshake.setOrigin("https://evil.example");

        assertThatThrownBy(() -> connect(token, handshake)).isInstanceOf(Exception.class);
    }

    @Test
    void clientsOnlyHearTheirOwnTurns() throws Exception {
        TestUser user = newUser();
        StompSession own = connect(user.token());
        own.subscribe("/queue/turns/" + user.id(), new StompSessionHandlerAdapter() {});
        Thread.sleep(500);
        assertThat(own.isConnected()).isTrue();

        assertRefused("/queue/turns/" + newUser().id(), user);
        assertRefused("/queue/turns/*", user);
        assertRefused("/topic/queues/*", user);
        assertRefused("/topic/**", user);
    }

    private void assertRefused(String destination, TestUser user) throws Exception {
        StompSession session = connect(user.token());
        session.subscribe(destination, new StompSessionHandlerAdapter() {});
        for (int i = 0; i < 50 && session.isConnected(); i++) {
            Thread.sleep(100);
        }
        assertThat(session.isConnected()).as(destination).isFalse();
    }
}
