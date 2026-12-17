package dev.poc.demo;

import java.util.Properties;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.info.BuildProperties;

import static org.assertj.core.api.Assertions.assertThat;

class HelloControllerTest {
    @ParameterizedTest
    @CsvSource({"test, localhost", "qa, demo-api-qa-123", "prod, demo-api-prod-456"})
    void greetingUsesBuildMetadataAndRuntimeIdentity(String environment, String hostname) {
        var properties = new Properties();
        properties.setProperty("name", "unit-test-api");
        properties.setProperty("version", "1.2.3-test");
        var controller = new HelloController(new BuildProperties(properties), environment, hostname);

        var greeting = controller.hello();

        assertThat(greeting.message()).isEqualTo("Hello from Spring Boot!");
        assertThat(greeting.application()).isEqualTo("unit-test-api");
        assertThat(greeting.version()).isEqualTo("1.2.3-test");
        assertThat(greeting.environment()).isEqualTo(environment);
        assertThat(greeting.hostname()).isEqualTo(hostname);
    }
}
