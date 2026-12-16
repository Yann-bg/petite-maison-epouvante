import { lireConfiguration } from './configuration';

describe('lireConfiguration', () => {
  const valide = { keycloak: { emetteur: 'https://auth.epouvante.local/realms/epouvante', client: 'epouvante-frontend' } };

  it('accepte une configuration complète en HTTPS', () => {
    expect(lireConfiguration(valide)).toEqual({
      keycloak: { emetteur: 'https://auth.epouvante.local/realms/epouvante', client: 'epouvante-frontend' },
    });
  });

  it('retire la barre oblique finale de l’émetteur (comparaison exacte avec iss)', () => {
    const config = lireConfiguration({ keycloak: { ...valide.keycloak, emetteur: 'https://auth.epouvante.local/realms/epouvante/' } });
    expect(config.keycloak.emetteur).toBe('https://auth.epouvante.local/realms/epouvante');
  });

  it('tolère HTTP pour localhost seulement (poste de développement)', () => {
    expect(lireConfiguration({ keycloak: { ...valide.keycloak, emetteur: 'http://localhost:8180/realms/epouvante' } }).keycloak.emetteur)
      .toBe('http://localhost:8180/realms/epouvante');
    expect(() => lireConfiguration({ keycloak: { ...valide.keycloak, emetteur: 'http://auth.epouvante.local/realms/epouvante' } }))
      .toThrow(/HTTPS/);
  });

  it.each([
    ['absente', null],
    ['sans keycloak', {}],
    ['émetteur manquant', { keycloak: { client: 'epouvante-frontend' } }],
    ['émetteur non URL', { keycloak: { emetteur: 'pas une adresse', client: 'epouvante-frontend' } }],
    ['client vide', { keycloak: { emetteur: valide.keycloak.emetteur, client: '  ' } }],
    ['client non texte', { keycloak: { emetteur: valide.keycloak.emetteur, client: 42 } }],
  ])('refuse une configuration %s', (_cas, brute) => {
    expect(() => lireConfiguration(brute)).toThrow(/config\.json/);
  });
});
