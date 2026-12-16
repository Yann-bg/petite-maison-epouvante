package fr.epouvante.notification.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import fr.epouvante.notification.TestcontainersConfiguration;

/**
 * Socle commun des tests d'intégration et d'acceptation : application complète sur un port aléatoire,
 * PostgreSQL et Kafka réels (Testcontainers). Le contexte Spring et les conteneurs sont partagés entre
 * toutes les classes de test : ils ne démarrent qu'une fois.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
public abstract class IntegrationBase {

    @LocalServerPort
    protected int port;

    @Autowired
    protected JdbcTemplate jdbc;

    @DynamicPropertySource
    static void proprietes(DynamicPropertyRegistry registre) {
        registre.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", JetonsSignes::adresseJwks);
        registre.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> JetonsSignes.EMETTEUR);
        registre.add("spring.kafka.admin.auto-create", () -> "true");
        // Erreur passagère : nouveaux essais rapprochés, pour des tests courts
        registre.add("notification.consommation.delai-initial", () -> "100ms");
        registre.add("notification.consommation.delai-max", () -> "500ms");
    }

    @BeforeEach
    protected void viderLaBase() {
        jdbc.execute("truncate table centre_interet, notification, evenement_traite");
    }
}
