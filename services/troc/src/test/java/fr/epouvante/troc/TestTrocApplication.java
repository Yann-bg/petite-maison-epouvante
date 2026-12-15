package fr.epouvante.troc;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.grafana.LgtmStackContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Lancement local sans installation : {@code ./mvnw spring-boot:test-run} démarre PostgreSQL, Kafka et
 * Grafana LGTM (traces et métriques) dans Docker, puis le service. Keycloak reste à lancer à part.
 */
public class TestTrocApplication {

    public static void main(String[] args) {
        SpringApplication.from(TrocApplication::main)
            .with(TestcontainersConfiguration.class, Observabilite.class)
            .run(args);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Observabilite {

        @Bean
        @ServiceConnection
        LgtmStackContainer grafana() {
            return new LgtmStackContainer(DockerImageName.parse("grafana/otel-lgtm:0.43.0"));
        }
    }
}
