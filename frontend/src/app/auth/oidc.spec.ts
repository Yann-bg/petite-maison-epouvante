import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ConfigurationService, authInterceptor, provideAuth } from 'angular-auth-oidc-client';
import { firstValueFrom } from 'rxjs';

import { Configuration } from '../configuration/configuration';
import { CONFIG_OIDC, STOCKAGE_OIDC, configurationOidc } from './oidc';
import { StockageJetons } from './stockage-jetons';

const CONFIGURATION: Configuration = {
  keycloak: { emetteur: 'https://auth.epouvante.local/realms/epouvante', client: 'epouvante-frontend' },
};

describe('configurationOidc', () => {
  const oidc = configurationOidc(CONFIGURATION, 'https://epouvante.local');

  it('utilise le flux Authorization Code avec PKCE sur le client public déclaré dans Keycloak', () => {
    expect(oidc).toMatchObject({
      authority: 'https://auth.epouvante.local/realms/epouvante',
      clientId: 'epouvante-frontend',
      responseType: 'code',
      scope: 'openid',
    });
  });

  it('revient exactement sur les adresses déclarées dans le realm (racine du site)', () => {
    expect(oidc.redirectUrl).toBe('https://epouvante.local/');
    expect(oidc.postLogoutRedirectUri).toBe('https://epouvante.local/');
  });

  it('renouvelle par jeton de rafraîchissement, sans iframe ni cookie tiers', () => {
    expect(oidc).toMatchObject({ useRefreshToken: true, silentRenew: true, renewTimeBeforeTokenExpiresInSeconds: 30 });
    expect(oidc.silentRenewUrl).toBeUndefined();
  });

  it('lit les rôles dans le jeton d’identité, pas dans userinfo qui ne les porte pas', () => {
    expect(oidc.autoUserInfo).toBe(false);
    expect(oidc.renewUserInfoAfterTokenRenew).toBe(false);
  });

  it('garde la validation de l’émetteur et du jeton d’identité', () => {
    expect(oidc.issValidationOff).not.toBe(true);
    expect(oidc.disableIdTokenValidation).not.toBe(true);
    expect(oidc.ignoreNonceAfterRefresh).not.toBe(true);
  });
});

describe('intercepteur de jeton', () => {
  let http: HttpClient;
  let serveur: HttpTestingController;

  beforeEach(async () => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor()])),
        provideHttpClientTesting(),
        provideAuth({
          config: {
            ...configurationOidc(CONFIGURATION, 'https://epouvante.local'),
            authWellknownEndpoints: { issuer: CONFIGURATION.keycloak.emetteur },
          },
        }),
        STOCKAGE_OIDC,
      ],
    });
    TestBed.inject(StockageJetons).write(
      CONFIG_OIDC,
      JSON.stringify({ authzData: 'jeton-acces', authnResult: { id_token: 'jeton-identite' } }),
    );
    await firstValueFrom(TestBed.inject(ConfigurationService).getOpenIDConfigurations());
    http = TestBed.inject(HttpClient);
    serveur = TestBed.inject(HttpTestingController);
  });

  afterEach(() => serveur.verify());

  it.each(['/api/troc/annonces', '/api/troc/moderation/annonces', '/api/notifications/centres-interet'])(
    'ajoute le jeton d’accès vers notre API (%s)',
    (url) => {
      http.get(url).subscribe();
      expect(serveur.expectOne(url).request.headers.get('Authorization')).toBe('Bearer jeton-acces');
    },
  );

  it.each([
    '/config.json',
    '/api/trocs-pirates',
    'https://pirate.example/api/troc/annonces',
    '//pirate.example/api/troc/annonces',
    'https://auth.epouvante.local/realms/epouvante/account',
  ])('n’envoie jamais le jeton ailleurs (%s)', (url) => {
    http.get(url).subscribe();
    expect(serveur.expectOne(url).request.headers.has('Authorization')).toBe(false);
  });
});
