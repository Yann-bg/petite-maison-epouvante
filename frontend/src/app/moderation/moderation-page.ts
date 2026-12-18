import { HttpErrorResponse } from '@angular/common/http';
import { Component, Injector, afterNextRender, computed, inject, input, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Observable } from 'rxjs';

import { AnnonceAModerer, AnnonceModeree } from '../api/modeles';
import { lireProbleme } from '../api/probleme';
import { TrocApi } from '../api/troc-api';
import { EtiquetteAnnonce } from '../annonces/etiquette-annonce';
import { Langue } from '../i18n/langue';
import { CleTexte } from '../i18n/traductions';
import { Annonceur } from '../shell/annonceur';
import { ErreurChargement } from '../shell/erreur-chargement';
import { numeroDePage } from '../shell/numeros';
import { Pagination } from '../shell/pagination';

const MOTIF_MAX = 500;

/**
 * File de modération (US-04). L'affichage est réservé au rôle MODERATEUR par une garde, mais chaque décision
 * est autorisée par le service troc : rôle, séparation des tâches (403) et décision jamais écrasée (409).
 */
@Component({
  selector: 'app-moderation-page',
  imports: [EtiquetteAnnonce, Pagination, ErreurChargement],
  templateUrl: './moderation-page.html',
  styleUrl: './moderation-page.css',
})
export class ModerationPage {
  private readonly api = inject(TrocApi);
  private readonly annonceur = inject(Annonceur);
  private readonly injector = inject(Injector);
  protected readonly langue = inject(Langue);

  readonly page = input<string>();
  private readonly numero = computed(() => numeroDePage(this.page()));

  protected readonly file = rxResource({
    params: () => ({ page: this.numero() - 1, taille: 10 }),
    stream: ({ params }) => this.api.fileModeration(params),
  });

  /** Annonce dont le formulaire de refus est ouvert (un seul à la fois). */
  protected readonly enRefus = signal<string | null>(null);
  protected readonly motif = signal('');
  protected readonly motifTente = signal(false);
  protected readonly envoi = signal(false);
  protected readonly succes = signal<string | null>(null);
  protected readonly alerte = signal<CleTexte | null>(null);

  protected readonly erreurMotif = computed<string | null>(() => {
    if (!this.motifTente()) {
      return null;
    }
    const motif = this.motif().trim();
    if (motif === '') {
      return this.langue.t('erreur.obligatoire');
    }
    return motif.length > MOTIF_MAX ? this.langue.t('erreur.maximum', { max: MOTIF_MAX }) : null;
  });

  protected valider(annonce: AnnonceAModerer): void {
    this.decider(annonce, this.api.valider(annonce.id), 'moderation.validee');
  }

  protected ouvrirRefus(annonce: AnnonceAModerer): void {
    this.enRefus.set(annonce.id);
    this.motif.set('');
    this.motifTente.set(false);
    afterNextRender(() => document.getElementById(`motif-${annonce.id}`)?.focus(), { injector: this.injector });
  }

  protected annulerRefus(annonce: AnnonceAModerer): void {
    this.enRefus.set(null);
    afterNextRender(() => document.getElementById(`refuser-${annonce.id}`)?.focus(), { injector: this.injector });
  }

  protected confirmerRefus(evenement: Event, annonce: AnnonceAModerer): void {
    evenement.preventDefault();
    this.motifTente.set(true);
    if (this.erreurMotif() !== null) {
      document.getElementById(`motif-${annonce.id}`)?.focus();
      return;
    }
    this.decider(annonce, this.api.refuser(annonce.id, this.motif().trim()), 'moderation.refusee');
  }

  protected saisirMotif(evenement: Event): void {
    this.motif.set((evenement.target as HTMLTextAreaElement).value);
  }

  private decider(annonce: AnnonceAModerer, decision: Observable<AnnonceModeree>, confirmation: CleTexte): void {
    if (this.envoi()) {
      return;
    }
    this.envoi.set(true);
    this.alerte.set(null);
    this.succes.set(null);
    decision.subscribe({
      next: () => {
        const message = this.langue.t(confirmation, { titre: annonce.titre });
        this.terminer();
        this.succes.set(message);
        this.annonceur.annoncer(message);
        this.file.reload();
      },
      error: (erreur: HttpErrorResponse) => {
        const probleme = lireProbleme(erreur);
        this.terminer();
        if (probleme.statut === 409) {
          this.alerte.set('moderation.dejaTraitee');
          this.file.reload();
        } else if (probleme.titre === 'auto-modération interdite') {
          this.alerte.set('moderation.auto');
        } else {
          this.alerte.set('app.erreur');
        }
      },
    });
  }

  private terminer(): void {
    this.envoi.set(false);
    this.enRefus.set(null);
  }
}
