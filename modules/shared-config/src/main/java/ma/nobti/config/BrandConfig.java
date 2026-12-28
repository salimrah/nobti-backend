package ma.nobti.config;

import ma.nobti.shared.domain.Brand;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BrandConfig {

    @Bean
    public Brand brand(@Value("${app.name}") String name, @Value("${app.domain}") String domain) {
        return new Brand(name, domain);
    }
}
