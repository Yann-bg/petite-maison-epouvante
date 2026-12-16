import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { AuthenticatedResult, OidcSecurityService, UserDataResult } from 'angular-auth-oidc-client';
import { of, throwError } from 'rxjs';

import { Langue } from '../i18n/langue';
import { Session, cheminDeRetour } from './session';

describe('Session', () => {
  const authentifie = signal<AuthenticatedResult>({ isAuthenticated: false, allConfigsAuthenticated: [] });
  const donnees = signal<UserDataResult>({ userData: null, allUserData: [] });
  const oidc = {
    authenticated: authentifie,
    userData: donnees,
    authorize: vi.fn(),
    logoffAndRevokeTokens: vi.fn(() => of(null)),
    checkAuth: vi.fn(() => of({ isAuthenticated: true })),
  };

  function connecter(revendications: Record<string, unknown>): void {
    authentifie.set({ isAuthenticated: true, allConfigsAuthenticated: [] });
    donnees.set({ userData: revendications, allUserData: [] });
  }

  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();
    history.replaceState(null, '', '/');
    authentifie.set({ isAuthenticated: false, allConfigsAuthenticated: [] });
    donnees.set({ userData: null, allUserData: [] });
    oidc.authorize.mockClear();
    oidc.logoffAndRevokeTokens.mockClear();
    oidc.checkAuth.mockClear();
    TestBed.configureTestingModule({ providers: [{ provide: OidcSecurityService, useValue: oidc }] });
  });

  it('est anonyme tant que la bibliothèque ne signale pas d’authentification', () => {
    const session = TestBed.inject(Session);
    expect(session.connecte()).toBe(false);
    expect(session.pseudonyme()).toBeNull();
    expect(session.estModerateur()).toBe(false);
  });

  it('lit le pseudonyme et le rôle MODERATEUR dans le jeton d’identité', () => {
    const session = TestBed.inject(Session);
    connecter({ sub: 'u-1', preferred_username: 'vampirella', realm_access: { roles: ['MEMBRE', 'MODERATEUR'] } });
    expect(session.connecte()).toBe(true);
    expect(session.pseudonyme()).toBe('vampirella');
    expect(session.estModerateur()).toBe(true);
  });

  it('un membre sans le rôle MODERATEUR ne voit pas la modération', () => {
    const session = TestBed.inject(Session);
    connecter({ sub: 'u-2', preferred_username: 'renfield', realm_access: { roles: ['MEMBRE'] } });
    expect(session.estModerateur()).toBe(false);
  });

  it.each([
    ['sans realm_access', {}],
    ['roles non tableau', { realm_access: { roles: 'MODERATEUR' } }],
    ['rôle d’un client homonyme', { resource_access: { troc: { roles: ['MODERATEUR'] } } }],
  ])('ignore une revendication de rôles mal formée (%s)', (_cas, revendications) => {
    const session = TestBed.inject(Session);
    connecter(revendications);
    expect(session.estModerateur()).toBe(false);
  });

  it('n’attribue aucun rôle après expiration de la session, même si les données restent', () => {
    const session = TestBed.inject(Session);
    connecter({ preferred_username: 'vampirella', realm_access: { roles: ['MODERATEUR'] } });
    authentifie.set({ isAuthenticated: false, allConfigsAuthenticated: [] });
    expect(session.estModerateur()).toBe(false);
    expect(session.pseudonyme()).toBeNull();
  });

  it('transmet la langue de l’interface à Keycloak (ui_locales)', () => {
    TestBed.inject(Langue).choisir('en');
    TestBed.inject(Session).connecter();
    expect(oidc.authorize).toHaveBeenCalledWith(undefined, { customParams: { ui_locales: 'en' } });
  });

  it('révoque les jetons à la déconnexion', () => {
    TestBed.inject(Session).deconnecter();
    expect(oidc.logoffAndRevokeTokens).toHaveBeenCalledOnce();
  });

  it('mémorise la page courante avant de partir vers Keycloak, puis y revient au démarrage', async () => {
    history.replaceState(null, '', '/annonces?categorie=FILMS&page=2');
    TestBed.inject(Session).connecter();
    history.replaceState(null, '', '/');

    await TestBed.inject(Session).demarrer();

    expect(oidc.checkAuth).toHaveBeenCalledOnce();
    expect(location.pathname + location.search).toBe('/annonces?categorie=FILMS&page=2');
    expect(sessionStorage.getItem('epouvante.retour')).toBeNull();
  });

  it('mémorise la page visée quand une garde demande la connexion', async () => {
    TestBed.inject(Session).connecter('/proposer');
    await TestBed.inject(Session).demarrer();
    expect(location.pathname).toBe('/proposer');
  });

  it('ne revient pas à la page mémorisée si la connexion a échoué', async () => {
    oidc.checkAuth.mockReturnValueOnce(of({ isAuthenticated: false }));
    sessionStorage.setItem('epouvante.retour', '/proposer');

    await TestBed.inject(Session).demarrer();

    expect(location.pathname).toBe('/');
    expect(sessionStorage.getItem('epouvante.retour')).toBeNull();
  });

  it('démarre même si Keycloak est injoignable (le catalogue reste public)', async () => {
    oidc.checkAuth.mockReturnValueOnce(throwError(() => new Error('réseau')));
    await expect(TestBed.inject(Session).demarrer()).resolves.toBeUndefined();
  });
});

describe('cheminDeRetour', () => {
  it.each(['/', '/annonces?page=2', '/annonces/3f2a#haut'])('accepte le chemin interne %s', (chemin) => {
    expect(cheminDeRetour(chemin)).toBe(chemin);
  });

  it.each([null, '', 'annonces', '//pirate.example/', '/\\pirate.example', 'https://pirate.example/', 'javascript:alert(1)', '/\t/pirate.example', '/\n/pirate.example'])(
    'refuse %s (redirection ouverte)',
    (valeur) => {
      expect(cheminDeRetour(valeur)).toBeNull();
    },
  );
});
