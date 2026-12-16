import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import {
  AnnonceAModerer,
  AnnonceCreee,
  AnnonceModeree,
  AnnoncePublique,
  Categorie,
  FileModeration,
  NouvelleAnnonce,
  PageAnnonces,
  Pagination,
} from './modeles';

const ANNONCES = '/api/troc/annonces';
const MODERATION = '/api/troc/moderation/annonces';

@Injectable({ providedIn: 'root' })
export class TrocApi {
  private readonly http = inject(HttpClient);

  annonces(criteres: Pagination & { readonly categorie: Categorie | null }): Observable<PageAnnonces> {
    let params = pagination(criteres);
    if (criteres.categorie !== null) {
      params = params.set('categorie', criteres.categorie);
    }
    return this.http.get<PageAnnonces>(ANNONCES, { params });
  }

  annonce(id: string): Observable<AnnoncePublique> {
    return this.http.get<AnnoncePublique>(`${ANNONCES}/${encodeURIComponent(id)}`);
  }

  /** Une contrepartie vide n'est pas envoyée : le service la refuserait pour un don. */
  proposer(annonce: NouvelleAnnonce): Observable<AnnonceCreee> {
    const { contrepartie, ...reste } = annonce;
    const corps = contrepartie?.trim() ? { ...reste, contrepartie } : reste;
    return this.http.post<AnnonceCreee>(ANNONCES, corps);
  }

  fileModeration(page: Pagination): Observable<FileModeration> {
    return this.http.get<FileModeration>(MODERATION, { params: pagination(page) });
  }

  valider(id: AnnonceAModerer['id']): Observable<AnnonceModeree> {
    return this.http.post<AnnonceModeree>(`${MODERATION}/${encodeURIComponent(id)}/validation`, null);
  }

  refuser(id: AnnonceAModerer['id'], motif: string): Observable<AnnonceModeree> {
    return this.http.post<AnnonceModeree>(`${MODERATION}/${encodeURIComponent(id)}/refus`, { motif });
  }
}

export function pagination({ page, taille }: Pagination): HttpParams {
  return new HttpParams().set('page', page).set('taille', taille);
}
