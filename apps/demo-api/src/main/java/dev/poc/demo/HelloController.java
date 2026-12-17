package dev.poc.demo;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HelloController {
    private final BuildProperties build;
    private final String environment;
    private final String hostname;

    public HelloController(BuildProperties build,
                           @Value("${app.environment}") String environment,
                           @Value("${HOSTNAME:localhost}") String hostname) {
        this.build = build;
        this.environment = environment;
        this.hostname = hostname;
    }

    @GetMapping({"/", "/api/hello"})
    public Greeting hello() {
        return new Greeting("Hello from Spring Boot!", build.getName(),
                build.getVersion(), environment, hostname);
    }

    public record Greeting(String message, String application, String version,
                           String environment, String hostname) {
    }
}
