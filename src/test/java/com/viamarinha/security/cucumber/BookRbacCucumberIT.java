package com.viamarinha.security.cucumber;

import org.junit.platform.suite.api.ConfigurationParameter;
import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectPackages;
import org.junit.platform.suite.api.Suite;

import static io.cucumber.junit.platform.engine.Constants.GLUE_PROPERTY_NAME;
import static io.cucumber.junit.platform.engine.Constants.PLUGIN_PROPERTY_NAME;
import static io.cucumber.junit.platform.engine.Constants.PLUGIN_PUBLISH_QUIET_PROPERTY_NAME;

/**
 * Point d'entrée Maven des scénarios Cucumber (étape 4 du chantier
 * docs/plan-testcontainers.md). Cette classe est vide par construction : les fichiers
 * .feature ne sont pas des classes Java, il leur faut une classe que Failsafe puisse
 * ramasser pour que le moteur Cucumber soit sollicité.
 *
 * <p>Le suffixe {@code IT} n'est pas décoratif : il place ces scénarios sous Failsafe
 * (donc sur {@code mvn verify}) et hors de Surefire, dont les includes par défaut ne
 * couvrent que {@code *Test}. Sans ça, {@code mvn test} démarrerait un conteneur Postgres
 * et cesserait d'être utilisable sans Docker.
 */
@Suite
@IncludeEngines("cucumber")
// ⚠️ @SelectPackages et non @SelectClasspathResource : `features` est un répertoire du
// classpath, donc un « package » aux yeux de JUnit. Le sélecteur de ressource fonctionne
// mais Cucumber émet un avertissement à chaque exécution en réclamant celui-ci.
@SelectPackages("features")
@ConfigurationParameter(key = GLUE_PROPERTY_NAME, value = "com.viamarinha.security.cucumber")
@ConfigurationParameter(key = PLUGIN_PROPERTY_NAME, value = "pretty, summary")
// Sans ce paramètre, Cucumber affiche à chaque exécution une invitation à publier les
// rapports sur cucumber.io — bruit inutile dans les logs de CI.
@ConfigurationParameter(key = PLUGIN_PUBLISH_QUIET_PROPERTY_NAME, value = "true")
class BookRbacCucumberIT {
}
