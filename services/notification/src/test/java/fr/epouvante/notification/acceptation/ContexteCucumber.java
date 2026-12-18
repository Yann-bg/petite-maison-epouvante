package fr.epouvante.notification.acceptation;

import fr.epouvante.notification.support.IntegrationBase;
import io.cucumber.java.Before;
import io.cucumber.spring.CucumberContextConfiguration;

/** Même contexte Spring que les tests d'intégration : conteneurs et application ne démarrent qu'une fois. */
@CucumberContextConfiguration
public class ContexteCucumber extends IntegrationBase {

    /** Chaque scénario part d'une base vide. */
    @Before
    public void scenarioIsole() {
        viderLaBase();
    }
}
