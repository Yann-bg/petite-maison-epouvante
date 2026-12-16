package fr.epouvante.notification.acceptation;

import static io.cucumber.junit.platform.engine.Constants.GLUE_PROPERTY_NAME;
import static io.cucumber.junit.platform.engine.Constants.PLUGIN_PROPERTY_NAME;

import org.junit.platform.suite.api.ConfigurationParameter;
import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectPackages;
import org.junit.platform.suite.api.Suite;

/**
 * Tests d'acceptation : les critères Gherkin du backlog ({@code src/test/resources/fonctionnalites}),
 * exécutés par Cucumber contre l'application complète (PostgreSQL et Kafka réels).
 * Lancés par Failsafe ({@code ./mvnw verify}) ; rapport HTML : {@code target/cucumber/rapport.html}.
 */
@Suite
@IncludeEngines("cucumber")
@SelectPackages("fonctionnalites")
@ConfigurationParameter(key = GLUE_PROPERTY_NAME, value = "fr.epouvante.notification.acceptation")
@ConfigurationParameter(key = PLUGIN_PROPERTY_NAME,
    value = "pretty, summary, html:target/cucumber/rapport.html, junit:target/cucumber/junit.xml")
class AcceptationIT {
}
