package ma.nobti.app.ops;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Stops a production start whose providers only pretend to work: test providers, unfinished ones, and
 * real ones without their credentials. Runs before any other bean is created.
 */
@Component
@Profile("prod")
public class ProductionProviderGuard implements BeanFactoryPostProcessor, EnvironmentAware {

    private static final Logger log = LoggerFactory.getLogger(ProductionProviderGuard.class);

    private static final String NONE = "none";

    /** Variable that selects a provider, and the settings each allowed provider needs. */
    private record Choice(String variable, String property, Map<String, List<Setting>> allowed) {}

    private record Setting(String variable, String property) {}

    private static final Setting TWILIO_SID = new Setting("TWILIO_ACCOUNT_SID", "twilio.accountSid");
    private static final Setting TWILIO_TOKEN = new Setting("TWILIO_AUTH_TOKEN", "twilio.authToken");

    private static final Choice SMS = new Choice("OTP_SMS_PROVIDER", "otp.providers.sms.active", Map.of(
            NONE, List.of(),
            "twilio", List.of(TWILIO_SID, TWILIO_TOKEN, new Setting("TWILIO_SMS_FROM", "otp.providers.sms.from")),
            "http", List.of(new Setting("OTP_SMS_HTTP_URL", "otp.providers.sms.http.url"))));
    private static final Choice WHATSAPP = new Choice("OTP_WHATSAPP_PROVIDER", "otp.providers.whatsapp.active", Map.of(
            NONE, List.of(),
            "twilio", List.of(TWILIO_SID, TWILIO_TOKEN,
                    new Setting("TWILIO_WHATSAPP_FROM", "otp.providers.whatsapp.from"))));
    private static final Choice EMAIL = new Choice("EMAIL_PROVIDER", "email.provider", Map.of(
            NONE, List.of(),
            "smtp", List.of(new Setting("MAIL_HOST", "spring.mail.host")),
            "sendgrid", List.of(new Setting("SENDGRID_API_KEY", "sendgrid.api-key"))));
    private static final Choice PUSH = new Choice("NOTIFICATION_PROVIDER", "app.notification.provider", Map.of(
            NONE, List.of(),
            "fcm", List.of(new Setting("FIREBASE_CREDENTIALS_B64", "app.firebase.credentials-b64"))));
    private static final Choice PAYMENT = new Choice("PAYMENT_GATEWAY", "payment.gateway", Map.of(
            NONE, List.of(),
            "manual", List.of(),
            "stripe", List.of(new Setting("STRIPE_SECRET_KEY", "app.stripe.secret-key"),
                    new Setting("STRIPE_WEBHOOK_SECRET", "app.stripe.webhook-secret"))));

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        List<String> problems = new ArrayList<>();
        for (Choice choice : List.of(SMS, WHATSAPP, EMAIL, PUSH, PAYMENT)) {
            check(choice, problems);
        }
        if (environment.getProperty("app.log-message-bodies", Boolean.class, false)) {
            problems.add("LOG_MESSAGE_BODIES must be false: it writes login codes to the log");
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Invalid production settings:\n - " + String.join("\n - ", problems));
        }
        if (isOff(SMS) && isOff(WHATSAPP) && isOff(EMAIL)) {
            log.warn("SMS, WhatsApp and email are all off: nobody can sign up, log in with a code "
                    + "or reset a password");
        }
    }

    private void check(Choice choice, List<String> problems) {
        String provider = value(choice.property());
        List<Setting> needed = choice.allowed().get(provider);
        if (needed == null) {
            problems.add(choice.variable() + "=" + provider + " is not allowed; use one of "
                    + choice.allowed().keySet().stream().sorted().toList());
            return;
        }
        for (Setting setting : needed) {
            if (value(setting.property()).isEmpty()) {
                problems.add(setting.variable() + " is required for " + choice.variable() + "=" + provider);
            }
        }
    }

    private boolean isOff(Choice choice) {
        return NONE.equals(value(choice.property()));
    }

    private String value(String property) {
        return environment.getProperty(property, "").trim();
    }
}
