package ma.nobti.identity.infrastructure.config;

import ma.nobti.shared.DomainService;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

@Configuration
@ComponentScan(
        basePackages = {
                "ma.nobti.identity.application",
                "ma.nobti.identity.domain",
                "ma.nobti.identity.domain.service"
        },
        includeFilters = @ComponentScan.Filter(
                type = FilterType.ANNOTATION,
                classes = {DomainService.class}
        )
)
public class DomainConfiguration {

}
