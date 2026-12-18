package fr.epouvante.troc;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Dépendances réelles et éphémères des tests d'intégration et d'acceptation : mêmes versions qu'en cluster
 * (PostgreSQL 18, Kafka 4.4). {@code @ServiceConnection} injecte leurs adresses dans la configuration Spring.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:18.7-alpine"));
    }

    @Bean
    @ServiceConnection
    KafkaContainer kafka() {
        // Testcontainers copie le script de démarrage de Kafka après la création du conteneur : s'il est
        // lancé trop tôt, le conteneur s'arrête avec le code 126 (constaté une fois en CI, le 17/12/2026).
        // Le conteneur est alors recréé, jusqu'à trois tentatives.
        return new KafkaContainer(DockerImageName.parse("apache/kafka:4.4.0")).withStartupAttempts(3);
    }
}
