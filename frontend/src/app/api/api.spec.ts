import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { NotificationsApi } from './notifications-api';
import { lireProbleme } from './probleme';
import { TrocApi } from './troc-api';

describe('clients d’API', () => {
  let serveur: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    serveur = TestBed.inject(HttpTestingController);
  });

  afterEach(() => serveur.verify());

  describe('TrocApi', () => {
    it('liste les annonces publiées d’une catégorie, page et taille explicites', () => {
      TestBed.inject(TrocApi).annonces({ categorie: 'FILMS', page: 2, taille: 12 }).subscribe();
      const requete = serveur.expectOne((r) => r.url === '/api/troc/annonces');
      expect(requete.request.method).toBe('GET');
      expect(requete.request.params.toString()).toBe('page=2&taille=12&categorie=FILMS');
    });

    it('n’envoie pas de filtre de catégorie pour « toutes »', () => {
      TestBed.inject(TrocApi).annonces({ categorie: null, page: 0, taille: 12 }).subscribe();
      expect(serveur.expectOne((r) => r.url === '/api/troc/annonces').request.params.has('categorie')).toBe(false);
    });

    it('encode l’identifiant dans le chemin (pas de traversée de chemin)', () => {
      TestBed.inject(TrocApi).annonce('../moderation/annonces').subscribe();
      expect(serveur.expectOne('/api/troc/annonces/..%2Fmoderation%2Fannonces').request.method).toBe('GET');
    });

    it('propose une annonce sans contrepartie vide', () => {
      TestBed.inject(TrocApi)
        .proposer({ titre: 'Affiche', description: 'x'.repeat(20), type: 'DON', categorie: 'AFFICHES', etat: 'BON', contrepartie: '  ' })
        .subscribe();
      const requete = serveur.expectOne('/api/troc/annonces');
      expect(requete.request.method).toBe('POST');
      expect(requete.request.body).toEqual({ titre: 'Affiche', description: 'x'.repeat(20), type: 'DON', categorie: 'AFFICHES', etat: 'BON' });
    });

    it('lit la file de modération et transmet les décisions', () => {
      const api = TestBed.inject(TrocApi);
      api.fileModeration({ page: 1, taille: 10 }).subscribe();
      expect(serveur.expectOne((r) => r.url === '/api/troc/moderation/annonces').request.params.toString()).toBe('page=1&taille=10');

      api.valider('a1').subscribe();
      const validation = serveur.expectOne('/api/troc/moderation/annonces/a1/validation');
      expect(validation.request.method).toBe('POST');
      expect(validation.request.body).toBeNull();

      api.refuser('a1', 'objet interdit').subscribe();
      const refus = serveur.expectOne('/api/troc/moderation/annonces/a1/refus');
      expect(refus.request.method).toBe('POST');
      expect(refus.request.body).toEqual({ motif: 'objet interdit' });
    });
  });

  describe('NotificationsApi', () => {
    it('lit et remplace les centres d’intérêt', () => {
      const api = TestBed.inject(NotificationsApi);
      api.centresInteret().subscribe();
      expect(serveur.expectOne('/api/notifications/centres-interet').request.method).toBe('GET');

      api.enregistrerCentresInteret(['FILMS', 'LIVRES']).subscribe();
      const ecriture = serveur.expectOne('/api/notifications/centres-interet');
      expect(ecriture.request.method).toBe('PUT');
      expect(ecriture.request.body).toEqual({ categories: ['FILMS', 'LIVRES'] });
    });

    it('pagine les notifications et marque une notification lue', () => {
      const api = TestBed.inject(NotificationsApi);
      api.notifications({ page: 0, taille: 20 }).subscribe();
      expect(serveur.expectOne((r) => r.url === '/api/notifications').request.params.toString()).toBe('page=0&taille=20');

      api.marquerLue('n/1').subscribe();
      const lecture = serveur.expectOne('/api/notifications/n%2F1/lue');
      expect(lecture.request.method).toBe('PUT');
    });
  });
});

describe('lireProbleme', () => {
  const erreur = (status: number, error: unknown) => new HttpErrorResponse({ status, error });

  it('lit les champs en erreur de validation (objet champ → message)', () => {
    expect(lireProbleme(erreur(400, { title: 'requête invalide', status: 400, champs: { titre: 'obligatoire' } }))).toEqual({
      statut: 400,
      titre: 'requête invalide',
      champs: ['titre'],
      statutAnnonce: null,
    });
  });

  it('lit les champs refusés pour coordonnées (liste)', () => {
    expect(lireProbleme(erreur(400, { title: 'coordonnées interdites', champs: ['description', 'titre'] })).champs).toEqual([
      'description',
      'titre',
    ]);
  });

  it('lit le statut actuel d’une annonce déjà traitée', () => {
    expect(lireProbleme(erreur(409, { title: 'annonce déjà traitée', statut: 'REFUSEE' })).statutAnnonce).toBe('REFUSEE');
  });

  it('tolère une réponse qui n’est pas un Problem Details (proxy, coupure réseau)', () => {
    expect(lireProbleme(erreur(0, new ProgressEvent('error')))).toEqual({ statut: 0, titre: null, champs: [], statutAnnonce: null });
    expect(lireProbleme(erreur(502, '<html>Bad Gateway</html>')).titre).toBeNull();
    expect(lireProbleme(erreur(400, { champs: [1, 'titre', null] })).champs).toEqual(['titre']);
  });
});
