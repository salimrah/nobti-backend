package ma.nobti.config;

import org.apache.http.config.SocketConfig;
import org.apache.http.client.config.RequestConfig;
import com.twilio.http.TwilioRestClient;
import com.twilio.http.NetworkHttpClient;
import com.twilio.Twilio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;

@Configuration
public class TwilioConfig {

    private static final Logger log = LoggerFactory.getLogger(TwilioConfig.class);
    private static final int TIMEOUT_MS = 5_000;

    @Value("${twilio.accountSid:}")
    private String accountSid;

    @Value("${twilio.authToken:}")
    private String authToken;

    @PostConstruct
    public void init() {
        if (accountSid != null && !accountSid.isEmpty() && authToken != null && !authToken.isEmpty()) {
            Twilio.init(accountSid, authToken);
            // The defaults of 10 and 30 seconds are too long for a user waiting for a code.
            var requests = RequestConfig.custom()
                    .setConnectTimeout(TIMEOUT_MS).setConnectionRequestTimeout(TIMEOUT_MS).setSocketTimeout(TIMEOUT_MS).build();
            var sockets = SocketConfig.custom().setSoTimeout(TIMEOUT_MS).build();
            Twilio.setRestClient(new TwilioRestClient.Builder(accountSid, authToken)
                    .httpClient(new NetworkHttpClient(requests, sockets)).build());
            log.info("Twilio SDK initialized");
        } else {
            log.warn("Twilio credentials not configured. SMS/WhatsApp OTP will not work.");
        }
    }
}
