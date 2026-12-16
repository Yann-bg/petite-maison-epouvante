package fr.epouvante.notification.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.listener.ListenerExecutionFailedException;

import fr.epouvante.notification.evenement.EvenementInvalideException;

/** Le motif d'un rejet est journalisé : il ne doit jamais recopier de donnée du message ou de la base. */
class ConfigurationNotificationTest {

    @Test
    void leMotifDUnEvenementInvalideEstConserve() {
        Exception erreur = new ListenerExecutionFailedException("échec",
            new EvenementInvalideException("JSON illisible", new IllegalStateException("{\"auteur\":\"alice\"}")));

        assertThat(ConfigurationNotification.motif(erreur)).isEqualTo("JSON illisible");
    }

    @Test
    void uneAutreErreurNeDonneQueSaClasse() {
        Exception erreur = new ListenerExecutionFailedException("échec",
            new DataIntegrityViolationException("Key (destinataire)=(alice) already exists"));

        assertThat(ConfigurationNotification.motif(erreur)).isEqualTo("DataIntegrityViolationException");
    }

    @Test
    void unMessageHorsContratOuUneContrainteVioleeSontDefinitifs() {
        assertThat(ConfigurationNotification.definitive(new ListenerExecutionFailedException("échec",
            new EvenementInvalideException("JSON illisible")))).isTrue();
        assertThat(ConfigurationNotification.definitive(new ListenerExecutionFailedException("échec",
            new DataIntegrityViolationException("contrainte")))).isTrue();
    }

    @Test
    void uneBaseIndisponibleEstPassagere() {
        assertThat(ConfigurationNotification.definitive(new ListenerExecutionFailedException("échec",
            new DataAccessResourceFailureException("connexion refusée")))).isFalse();
    }
}
