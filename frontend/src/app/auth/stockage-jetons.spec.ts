import { StockageJetons } from './stockage-jetons';

/**
 * La bibliothèque OIDC range tout son état dans un seul objet JSON par configuration.
 * Les jetons ne doivent jamais atteindre le stockage du navigateur ; les valeurs à usage unique de la
 * redirection (vérificateur PKCE, state, nonce) doivent, elles, survivre à l'aller-retour vers Keycloak.
 */
describe('StockageJetons', () => {
  const CONFIG = '0';
  let stockage: StockageJetons;

  const etat = {
    codeVerifier: 'verificateur-pkce',
    authStateControl: 'state-123',
    authNonce: 'nonce-456',
    authnResult: { access_token: 'jeton-acces', id_token: 'jeton-identite', refresh_token: 'jeton-rafraichissement' },
    authzData: 'jeton-acces',
    reusable_refresh_token: 'jeton-rafraichissement',
    userData: { preferred_username: 'alice' },
  };

  beforeEach(() => {
    sessionStorage.clear();
    localStorage.clear();
    stockage = new StockageJetons();
  });

  it('relit exactement ce qui a été écrit', () => {
    stockage.write(CONFIG, JSON.stringify(etat));

    expect(JSON.parse(stockage.read(CONFIG)!)).toEqual(etat);
  });

  it("n'écrit aucun jeton ni aucune donnée personnelle dans le stockage du navigateur", () => {
    stockage.write(CONFIG, JSON.stringify(etat));

    const navigateur = JSON.stringify({ ...sessionStorage }) + JSON.stringify({ ...localStorage });
    for (const secret of ['jeton-acces', 'jeton-identite', 'jeton-rafraichissement', 'alice']) {
      expect(navigateur).not.toContain(secret);
    }
  });

  it("garde les valeurs de la redirection en sessionStorage, pour le retour de Keycloak", () => {
    stockage.write(CONFIG, JSON.stringify(etat));

    // Nouvelle instance = page rechargée par le retour de Keycloak : la mémoire est vide
    const apresRedirection = JSON.parse(new StockageJetons().read(CONFIG)!);

    expect(apresRedirection).toEqual({ codeVerifier: 'verificateur-pkce', authStateControl: 'state-123', authNonce: 'nonce-456' });
    expect(localStorage.length).toBe(0);
  });

  it('perd les jetons quand la page est rechargée', () => {
    stockage.write(CONFIG, JSON.stringify(etat));

    const apresRechargement = JSON.parse(new StockageJetons().read(CONFIG)!);

    expect(apresRechargement.authnResult).toBeUndefined();
    expect(apresRechargement.authzData).toBeUndefined();
  });

  it("retire une clé de l'un et l'autre stockage", () => {
    stockage.write(CONFIG, JSON.stringify(etat));

    stockage.remove(CONFIG);

    expect(stockage.read(CONFIG)).toBeNull();
    expect(sessionStorage.length).toBe(0);
  });

  it('vide tout à la déconnexion', () => {
    stockage.write(CONFIG, JSON.stringify(etat));
    stockage.write('autre', JSON.stringify({ authzData: 'x', codeVerifier: 'y' }));

    stockage.clear();

    expect(stockage.read(CONFIG)).toBeNull();
    expect(stockage.read('autre')).toBeNull();
    expect(sessionStorage.length).toBe(0);
  });

  it("ne touche pas aux clés du navigateur qui ne lui appartiennent pas", () => {
    sessionStorage.setItem('autre-application', 'conservee');
    stockage.write(CONFIG, JSON.stringify(etat));

    stockage.clear();

    expect(sessionStorage.getItem('autre-application')).toBe('conservee');
  });

  it("renvoie null pour une configuration inconnue", () => {
    expect(stockage.read('inconnue')).toBeNull();
  });
});
