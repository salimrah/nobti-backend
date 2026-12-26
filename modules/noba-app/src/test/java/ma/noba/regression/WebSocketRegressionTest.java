package ma.noba.regression;

import org.junit.jupiter.api.Disabled;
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
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebSocketRegressionTest extends RegressionTestSupport {

    private StompSession connect(String token) throws Exception {
        var client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new SimpleMessageConverter());
        var headers = new StompHeaders();
        if (token != null) {
            headers.add("Authorization", "Bearer " + token);
        }
        return client.connectAsync("ws://localhost:" + port + "/ws/websocket", new WebSocketHttpHeaders(), headers,
                new StompSessionHandlerAdapter() {}).get(5, TimeUnit.SECONDS);
    }

    @Test
    @Disabled("Enabled in PR 1.9 — P0-06")
    void anonymousClientsCannotConnect() {
        assertThatThrownBy(() -> connect(null)).isInstanceOf(Exception.class);
    }

    @Test
    @Disabled("Enabled in PR 1.9 — P0-06")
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
        assertThat(received.poll(5, TimeUnit.SECONDS)).isNotNull();
        received.clear();

        connect(newUser().token()).send(topic, "{\"forged\":true}".getBytes(StandardCharsets.UTF_8));

        String next;
        while ((next = received.poll(1, TimeUnit.SECONDS)) != null) {
            assertThat(next).doesNotContain("forged");
        }
    }
}
