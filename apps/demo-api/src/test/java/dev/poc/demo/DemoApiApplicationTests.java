package dev.poc.demo;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.environment=test")
class DemoApiApplicationTests {
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT =
            new ParameterizedTypeReference<>() { };

    @Autowired
    private TestRestTemplate client;

    @Test
    void greetingIncludesReleaseAndRuntimeIdentity() {
        for (String path : new String[]{"/", "/api/hello"}) {
            var response = client.getForEntity(path, HelloController.Greeting.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().message()).isEqualTo("Hello from Spring Boot!");
            assertThat(response.getBody().application()).isEqualTo("demo-api");
            assertThat(response.getBody().version()).isNotBlank();
            assertThat(response.getBody().environment()).isEqualTo("test");
            assertThat(response.getBody().hostname()).isNotBlank();
        }
    }

    @Test
    void healthProbesAreAvailable() {
        for (String path : new String[]{"/actuator/health",
                "/actuator/health/liveness", "/actuator/health/readiness"}) {
            var response = client.exchange(path, HttpMethod.GET, null, JSON_OBJECT);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).containsEntry("status", "UP");
        }
    }

    @Test
    void buildInfoIsAvailable() {
        var response = client.exchange("/actuator/info", HttpMethod.GET, null, JSON_OBJECT);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsKey("build");
    }

    @Test
    void sensitiveActuatorEndpointsAreNotExposed() {
        assertThat(client.getForEntity("/actuator/env", String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }
}
