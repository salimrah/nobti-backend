package ma.nobti.app.ops;

import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;
import ma.nobti.app.push.DisabledPushGateway;
import ma.nobti.app.push.LogPushGateway;
import ma.nobti.config.FirebaseConfig;
import ma.nobti.payment.infra.gateway.DisabledPaymentGateway;
import ma.nobti.payment.infra.gateway.LogPaymentGatewayAdapter;
import ma.nobti.payment.infra.gateway.ManualPaymentGateway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.mail.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs against the real application.properties and application-prod.properties. */
class ProductionProviderGuardTest {

    private final ApplicationContextRunner production = new ApplicationContextRunner()
            .withPropertyValues("spring.profiles.active=prod")
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class))
            .withUserConfiguration(ProductionProviderGuard.class, FirebaseConfig.class,
                    DisabledPushGateway.class, LogPushGateway.class,
                    DisabledPaymentGateway.class, ManualPaymentGateway.class, LogPaymentGatewayAdapter.class);

    private void refuses(String expected, String... settings) {
        production.withPropertyValues(settings).run(context ->
                assertThat(context).getFailure().hasMessageContaining(expected));
    }

    private void accepts(String... settings) {
        production.withPropertyValues(settings).run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void everythingIsOffByDefault() {
        production.run(context -> assertThat(context).hasNotFailed()
                .hasSingleBean(ProductionProviderGuard.class)
                .hasSingleBean(DisabledPushGateway.class).doesNotHaveBean(LogPushGateway.class)
                .hasSingleBean(DisabledPaymentGateway.class).doesNotHaveBean(LogPaymentGatewayAdapter.class));
    }

    @Test
    void refusesTestAndUnfinishedProviders() {
        refuses("OTP_SMS_PROVIDER=log", "OTP_SMS_PROVIDER=log");
        refuses("OTP_SMS_PROVIDER=aws-sns", "OTP_SMS_PROVIDER=aws-sns");
        refuses("OTP_WHATSAPP_PROVIDER=log", "OTP_WHATSAPP_PROVIDER=log");
        refuses("OTP_WHATSAPP_PROVIDER=official-api", "OTP_WHATSAPP_PROVIDER=official-api");
        refuses("EMAIL_PROVIDER=log", "EMAIL_PROVIDER=log");
        refuses("NOTIFICATION_PROVIDER=log", "NOTIFICATION_PROVIDER=log");
        refuses("LOG_MESSAGE_BODIES", "LOG_MESSAGE_BODIES=true");
    }

    @Test
    void refusesProvidersWithoutCredentials() {
        refuses("TWILIO_ACCOUNT_SID", "OTP_SMS_PROVIDER=twilio");
        refuses("TWILIO_SMS_FROM", "OTP_SMS_PROVIDER=twilio", "TWILIO_ACCOUNT_SID=x", "TWILIO_AUTH_TOKEN=x");
        refuses("TWILIO_WHATSAPP_FROM", "OTP_WHATSAPP_PROVIDER=twilio");
        refuses("OTP_SMS_HTTP_URL", "OTP_SMS_PROVIDER=http");
        refuses("MAIL_HOST", "EMAIL_PROVIDER=smtp");
        refuses("SENDGRID_API_KEY", "EMAIL_PROVIDER=sendgrid");
        refuses("FIREBASE_CREDENTIALS_B64", "NOTIFICATION_PROVIDER=fcm");
        refuses("STRIPE_SECRET_KEY", "PAYMENT_GATEWAY=stripe");
        refuses("STRIPE_WEBHOOK_SECRET", "PAYMENT_GATEWAY=stripe", "STRIPE_SECRET_KEY=x");
    }

    @Test
    void acceptsCompleteProviders() {
        accepts("OTP_SMS_PROVIDER=twilio", "TWILIO_ACCOUNT_SID=x", "TWILIO_AUTH_TOKEN=x", "TWILIO_SMS_FROM=+1");
        accepts("OTP_SMS_PROVIDER=http", "OTP_SMS_HTTP_URL=https://sms.example");
        accepts("EMAIL_PROVIDER=sendgrid", "SENDGRID_API_KEY=x");
        accepts("PAYMENT_GATEWAY=manual");
        accepts("PAYMENT_GATEWAY=stripe", "STRIPE_SECRET_KEY=x", "STRIPE_WEBHOOK_SECRET=x");
    }

    @Test
    void smtpSettingsReachTheMailSender() {
        production.withPropertyValues("EMAIL_PROVIDER=smtp", "MAIL_HOST=smtp.example", "MAIL_USERNAME=user")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var sender = context.getBean(JavaMailSenderImpl.class);
                    assertThat(sender.getHost()).isEqualTo("smtp.example");
                    assertThat(sender.getPort()).isEqualTo(587);
                    assertThat(sender.getUsername()).isEqualTo("user");
                    assertThat(sender.getJavaMailProperties()).containsEntry("mail.smtp.starttls.required", "true");
                });
    }

    @Test
    void firebaseReadsTheKeyFromTheEnvironment() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        String key = Base64.getEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded());
        String json = """
                {"type": "service_account", "project_id": "test", "private_key_id": "1", "client_id": "1",
                 "client_email": "test@test.iam.gserviceaccount.com",
                 "private_key": "-----BEGIN PRIVATE KEY-----\\n%s\\n-----END PRIVATE KEY-----\\n"}
                """.formatted(key);
        String encoded = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        try {
            production.withPropertyValues("NOTIFICATION_PROVIDER=fcm", "FIREBASE_CREDENTIALS_B64=" + encoded)
                    .run(context -> assertThat(context).hasNotFailed().hasSingleBean(FirebaseMessaging.class));
        } finally {
            FirebaseApp.getApps().forEach(FirebaseApp::delete);
        }
    }
}
