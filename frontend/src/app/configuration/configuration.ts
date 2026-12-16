import { InjectionToken } from '@angular/core';

/**
 * Configuration d'exécution, lue dans /config.json avant le démarrage d'Angular.
 *
 * La même image sert tous les environnements : seule l'adresse de Keycloak change, et elle est injectée au
 * démarrage du conteneur (gabarit envsubst). Aucune valeur secrète ici : le client est public (PKCE).
 */
export interface Configuration {
  readonly keycloak: {
    /** Émetteur du realm, comparé exactement à la revendication iss des jetons. */
    readonly emetteur: string;
    readonly client: string;
  };
}

export const CONFIGURATION = new InjectionToken<Configuration>('Configuration d’exécution');

const HOTES_LOCAUX: ReadonlySet<string> = new Set(['localhost', '127.0.0.1', '[::1]']);

/** Valide le contenu brut de config.json ; lève une erreur explicite plutôt que de démarrer mal configuré. */
export function lireConfiguration(brute: unknown): Configuration {
  const keycloak = estObjet(brute) ? brute['keycloak'] : undefined;
  if (!estObjet(keycloak)) {
    throw new Error('config.json : section « keycloak » absente');
  }
  const client = keycloak['client'];
  if (typeof client !== 'string' || client.trim() === '') {
    throw new Error('config.json : « keycloak.client » doit être un texte non vide');
  }
  return { keycloak: { emetteur: lireEmetteur(keycloak['emetteur']), client: client.trim() } };
}

function lireEmetteur(valeur: unknown): string {
  if (typeof valeur !== 'string' || !URL.canParse(valeur)) {
    throw new Error('config.json : « keycloak.emetteur » doit être une adresse absolue');
  }
  const adresse = new URL(valeur);
  const local = HOTES_LOCAUX.has(adresse.hostname);
  if (adresse.protocol !== 'https:' && !(adresse.protocol === 'http:' && local)) {
    throw new Error('config.json : « keycloak.emetteur » doit être en HTTPS (HTTP toléré pour localhost)');
  }
  // Barres finales retirées sans expression régulière (aucun retour arrière possible)
  let fin = valeur.length;
  while (fin > 0 && valeur[fin - 1] === '/') {
    fin--;
  }
  return valeur.slice(0, fin);
}

function estObjet(valeur: unknown): valeur is Record<string, unknown> {
  return typeof valeur === 'object' && valeur !== null;
}
