import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { Categorie, CentresInteret, PageNotifications, Pagination } from './modeles';
import { pagination } from './troc-api';

const BASE = '/api/notifications';

/** Le membre est toujours celui du jeton : aucune adresse ne contient son identifiant. */
@Injectable({ providedIn: 'root' })
export class NotificationsApi {
  private readonly http = inject(HttpClient);

  centresInteret(): Observable<CentresInteret> {
    return this.http.get<CentresInteret>(`${BASE}/centres-interet`);
  }

  /** La liste remplace la précédente ; une liste vide retire tous les centres d'intérêt. */
  enregistrerCentresInteret(categories: readonly Categorie[]): Observable<CentresInteret> {
    return this.http.put<CentresInteret>(`${BASE}/centres-interet`, { categories });
  }

  notifications(page: Pagination): Observable<PageNotifications> {
    return this.http.get<PageNotifications>(BASE, { params: pagination(page) });
  }

  marquerLue(id: string): Observable<void> {
    return this.http.put<void>(`${BASE}/${encodeURIComponent(id)}/lue`, null);
  }
}
