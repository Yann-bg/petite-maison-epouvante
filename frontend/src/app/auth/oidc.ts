import { EnvironmentProviders, Provider, inject, provideAppInitializer } from '@angular/core';
import { AbstractSecurityStorage, LogLevel, OpenIdConfiguration, provideAuth } from 'angular-auth-oidc-client';

import { Configuration } from '../configuration/configuration';
import { Session } from './session';
import { StockageJetons } from './stockage-jetons';

/** Identifiant de la configuration dans la bibliothèque, et clé de son état dans le stockage. */
export const CONFIG_OIDC = 'epouvante';

/**
 * Client OIDC « epouvante-frontend » (keycloak/realm/epouvante-realm.json) : public, Authorization Code + PKCE
 * S256, jetons de rafraîchissement à usage unique (revokeRefreshToken, refreshTokenMaxReuse 0).
 *
 * Le jeton d'accès n'est joint qu'aux chemins relatifs de nos deux API : la bibliothèque compare l'adresse
 * de la requête par préfixe, donc une adresse absolue (autre origine) ne correspond jamais.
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
    secureRoutes: ['/api/troc/', '/api/notifications/'],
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
