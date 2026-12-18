import { HttpInterceptorFn } from '@angular/common/http';
import { EnvironmentProviders, Provider, inject, provideAppInitializer } from '@angular/core';
import { AbstractSecurityStorage, LogLevel, OpenIdConfiguration, authInterceptor, provideAuth } from 'angular-auth-oidc-client';

import { Configuration } from '../configuration/configuration';
import { Session } from './session';
import { StockageJetons } from './stockage-jetons';

/** Identifiant de la configuration dans la bibliothèque, et clé de son état dans le stockage. */
export const CONFIG_OIDC = 'epouvante';

/** Chemins de nos deux API : le préfixe exact, suivi d'une barre ou de rien (paramètres compris à part). */
const API_PROTEGEES = /^\/api\/(troc|notifications)(\/|$)/;

/**
 * Intercepteur de la bibliothèque, réservé aux chemins de nos API : sa comparaison par préfixe enverrait
 * sinon le jeton à /api/notifications-x ou /api/trocs.
 */
export function intercepteurJeton(): HttpInterceptorFn {
  const intercepteur = authInterceptor();
  return (requete, suivant) => (API_PROTEGEES.test(requete.url) ? intercepteur(requete, suivant) : suivant(requete));
}

/**
 * Client OIDC « epouvante-frontend » (keycloak/realm/epouvante-realm.json) : public, Authorization Code + PKCE
 * S256, jetons de rafraîchissement à usage unique (revokeRefreshToken, refreshTokenMaxReuse 0).
 *
 * Le jeton d'accès n'est joint qu'aux chemins relatifs de nos deux API : la bibliothèque compare l'adresse
 * de la requête par préfixe, donc une adresse absolue (autre origine) ne correspond jamais. Les préfixes
 * n'ont pas de barre finale, car la liste des notifications est appelée sur /api/notifications même
 * (paramètres à part) ; intercepteurJeton écarte avant eux les chemins voisins comme /api/notifications-x.
 */
export function configurationOidc(config: Configuration, origine: string): OpenIdConfiguration {
  const racine = `${origine}/`;
  return {
    configId: CONFIG_OIDC,
    authority: config.keycloak.emetteur,
    clientId: config.keycloak.client,
    redirectUrl: racine,
    postLogoutRedirectUri: racine,
    responseType: 'code',
    scope: 'openid',
    useRefreshToken: true,
    silentRenew: true,
    renewTimeBeforeTokenExpiresInSeconds: 30,
    autoUserInfo: false,
    renewUserInfoAfterTokenRenew: false,
    secureRoutes: ['/api/troc', '/api/notifications'],
    logLevel: LogLevel.Warn,
  };
}

/** Jetons en mémoire, état non secret du flux en sessionStorage (voir StockageJetons). */
export const STOCKAGE_OIDC: Provider = { provide: AbstractSecurityStorage, useExisting: StockageJetons };

export function fournisseursAuthentification(config: Configuration, origine: string): (Provider | EnvironmentProviders)[] {
  return [
    provideAuth({ config: configurationOidc(config, origine) }),
    STOCKAGE_OIDC,
    // Avant le premier routage : traite le retour de Keycloak et restaure la page d'origine
    provideAppInitializer(() => inject(Session).demarrer()),
  ];
}
