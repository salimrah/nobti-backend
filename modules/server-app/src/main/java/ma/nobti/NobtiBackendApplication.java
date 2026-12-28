package ma.nobti;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class NobtiBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(NobtiBackendApplication.class, args);
    }
}
