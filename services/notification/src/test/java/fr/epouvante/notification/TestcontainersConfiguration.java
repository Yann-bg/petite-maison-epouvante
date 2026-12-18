package fr.epouvante.notification;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Dépendances réelles et éphémères des tests d'intégration et d'acceptation : mêmes versions qu'en cluster
 * (PostgreSQL 18, Kafka 4.4). {@code @ServiceConnection} injecte leurs adresses dans la configuration Spring.
 *
 * <p>Les topics sont déclarés comme le fait Strimzi en cluster ({@code KafkaTopic}, 3 partitions) et créés au
 * démarrage du contexte, avant les écouteurs (propriété {@code spring.kafka.admin.auto-create=true}, réservée
 * aux tests et au lancement local).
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

    @Bean
    NewTopic annoncesPubliees() {
        return new NewTopic("annonce.publiee", 3, (short) 1);
    }

    @Bean
    NewTopic annoncesPublieesRebut() {
        return new NewTopic("annonce.publiee.dlt", 3, (short) 1);
    }
}
