package fr.epouvante.notification;

import java.util.Arrays;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.grafana.LgtmStackContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Lancement local sans installation : {@code ./mvnw spring-boot:test-run} démarre PostgreSQL, Kafka et
 * Grafana LGTM (traces et métriques) dans Docker, puis le service. Keycloak reste à lancer à part.
 * PostgreSQL est éphémère : adresse et mot de passe sont fournis par Testcontainers.
 */
public class TestNotificationApplication {

    public static void main(String[] args) {
        SpringApplication.from(NotificationApplication::main)
            .with(TestcontainersConfiguration.class, Observabilite.class)
            .run(avecTopics(args));
    }

    /** Crée les topics déclarés par TestcontainersConfiguration (rôle de Strimzi en cluster). */
    private static String[] avecTopics(String[] args) {
        String[] complets = Arrays.copyOf(args, args.length + 1);
        complets[args.length] = "--spring.kafka.admin.auto-create=true";
        return complets;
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
