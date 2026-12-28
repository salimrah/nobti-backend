package ma.nobti.app.ops;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Morocco stays on GMT since 2026-09-20. A Java runtime with older zone data still says UTC+1, which
 * moves every opening hour and booking by an hour, so production does not start with one.
 */
@Component
public class TimeZoneDataGuard implements BeanFactoryPostProcessor, EnvironmentAware {

    private static final Logger log = LoggerFactory.getLogger(TimeZoneDataGuard.class);
    private static final Instant AFTER_THE_CHANGE = Instant.parse("2026-12-01T12:00:00Z");

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        if (isCurrent()) {
            return;
        }
        String problem = "Java " + Runtime.version() + " has outdated time zone data: times in Morocco are an hour "
                + "off. Update to Java 21.0.13 or newer";
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            throw new IllegalStateException(problem);
        }
        log.warn(problem);
    }

    static boolean isCurrent() {
        return ZoneId.of("Africa/Casablanca").getRules().getOffset(AFTER_THE_CHANGE).equals(ZoneOffset.UTC);
    }
}
