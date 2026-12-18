import { bootstrapApplication } from '@angular/platform-browser';

import { App } from './app/app';
import { configurationApplication } from './app/app.config';
import { lireConfiguration } from './app/configuration/configuration';
import { appliquerTheme } from './app/theme/theme';

appliquerTheme(document.documentElement);

/**
 * La configuration (adresse de Keycloak) est lue avant le démarrage : la même image sert tous les
 * environnements. Sans elle, l'application refuse de démarrer plutôt que de fonctionner à moitié.
 */
fetch('/config.json', { cache: 'no-store' })
  .then((reponse) => {
    if (!reponse.ok) {
      throw new Error(`config.json : HTTP ${reponse.status}`);
    }
    return reponse.json();
  })
  .then((brute: unknown) => bootstrapApplication(App, configurationApplication(lireConfiguration(brute), location.origin)))
  .catch((erreur: unknown) => {
    console.error(erreur);
    const message = document.createElement('p');
    message.setAttribute('role', 'alert');
    message.textContent =
      document.documentElement.lang === 'en'
        ? 'The application could not start. Please try again later.'
        : "L'application n'a pas pu démarrer. Réessayez plus tard.";
    document.body.replaceChildren(message);
  });
