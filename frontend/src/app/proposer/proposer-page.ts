import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, ElementRef, Injector, afterNextRender, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AbstractControl, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';

import { AnnonceCreee, CATEGORIES, Categorie, ETATS, EtatObjet, TYPES, TypeAnnonce } from '../api/modeles';
import { lireProbleme } from '../api/probleme';
import { TrocApi } from '../api/troc-api';
import { Session } from '../auth/session';
import { Langue } from '../i18n/langue';
import { CleTexte } from '../i18n/traductions';
import { Annonceur } from '../shell/annonceur';

type Champ = 'titre' | 'description' | 'type' | 'categorie' | 'etat' | 'contrepartie';

/** Mêmes bornes que NouvelleAnnonce côté service : le client guide, le service reste l'autorité. */
const LONGUEURS: Partial<Record<Champ, { min?: number; max: number }>> = {
  titre: { min: 5, max: 80 },
  description: { min: 20, max: 2000 },
  contrepartie: { max: 200 },
};

const ORDRE: readonly Champ[] = ['titre', 'description', 'type', 'categorie', 'etat', 'contrepartie'];

interface ErreurResumee {
  readonly champ: Champ;
  readonly ancre: string;
  readonly message: string;
}

@Component({
  selector: 'app-proposer-page',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './proposer-page.html',
  styleUrl: './proposer-page.css',
})
export class ProposerPage {
  private readonly api = inject(TrocApi);
  private readonly annonceur = inject(Annonceur);
  private readonly injector = inject(Injector);
  protected readonly session = inject(Session);
  protected readonly langue = inject(Langue);

  protected readonly types = TYPES;
  protected readonly categories = CATEGORIES;
  protected readonly etats = ETATS;

  protected readonly formulaire = new FormGroup({
    titre: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.minLength(5), Validators.maxLength(80)] }),
    description: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.minLength(20), Validators.maxLength(2000)],
    }),
    type: new FormControl<TypeAnnonce | null>(null, Validators.required),
    categorie: new FormControl<Categorie | ''>('', { nonNullable: true, validators: Validators.required }),
    etat: new FormControl<EtatObjet | ''>('', { nonNullable: true, validators: Validators.required }),
    contrepartie: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(200)] }),
  });

  protected readonly tentative = signal(false);
  protected readonly envoi = signal(false);
  protected readonly resume = signal<readonly ErreurResumee[]>([]);
  protected readonly erreursServeur = signal<Partial<Record<Champ, CleTexte>>>({});
  protected readonly alerte = signal<'session' | 'panne' | null>(null);
  protected readonly creee = signal<AnnonceCreee | null>(null);

  private readonly resumeErreurs = viewChild<ElementRef<HTMLElement>>('resumeErreurs');
  private readonly confirmation = viewChild<ElementRef<HTMLElement>>('confirmation');

  constructor() {
    const destruction = inject(DestroyRef);
    for (const champ of ORDRE) {
      // Corriger un champ retire l'erreur que le service y avait signalée
      const controle: AbstractControl = this.formulaire.controls[champ];
      controle.valueChanges.pipe(takeUntilDestroyed(destruction)).subscribe(() => {
        if (this.erreursServeur()[champ]) {
          this.erreursServeur.update(({ [champ]: _retire, ...reste }) => reste);
        }
      });
    }
    // Un don n'a pas de contrepartie : le service la refuserait
    this.formulaire.controls.type.valueChanges.pipe(takeUntilDestroyed(destruction)).subscribe((type) => {
      if (type === 'DON') {
        this.formulaire.controls.contrepartie.reset('');
      }
    });
  }

  protected envoyer(evenement: Event): void {
    evenement.preventDefault();
    if (this.envoi()) {
      return;
    }
    this.tentative.set(true);
    this.alerte.set(null);
    this.erreursServeur.set({});
    if (this.formulaire.invalid) {
      this.formulaire.markAllAsTouched();
      this.montrerResume();
      return;
    }
    this.resume.set([]);
    const valeur = this.formulaire.getRawValue();
    this.envoi.set(true);
    this.api
      .proposer({
        titre: valeur.titre.trim(),
        description: valeur.description.trim(),
        type: valeur.type!,
        categorie: valeur.categorie as Categorie,
        etat: valeur.etat as EtatObjet,
        contrepartie: valeur.type === 'ECHANGE' ? valeur.contrepartie.trim() : null,
      })
      .subscribe({
        next: (creee) => {
          this.envoi.set(false);
          this.creee.set(creee);
          this.annonceur.annoncer(this.langue.t(creee.statut === 'PUBLIEE' ? 'proposer.publiee' : 'proposer.aVerifier'));
          afterNextRender(() => this.confirmation()?.nativeElement.focus(), { injector: this.injector });
        },
        error: (erreur: HttpErrorResponse) => this.traiterErreur(erreur),
      });
  }

  protected recommencer(): void {
    this.formulaire.reset();
    this.tentative.set(false);
    this.resume.set([]);
    this.creee.set(null);
  }

  /** Message de l'erreur d'un champ, ou null : client (après une tentative ou une sortie du champ) puis service. */
  protected erreur(champ: Champ): string | null {
    const serveur = this.erreursServeur()[champ];
    if (serveur) {
      return this.langue.t(serveur);
    }
    const controle = this.formulaire.controls[champ];
    if (controle.valid || !(controle.touched || this.tentative())) {
      return null;
    }
    if (controle.hasError('required')) {
      return this.langue.t('erreur.obligatoire');
    }
    const bornes = LONGUEURS[champ]!;
    return bornes.min === undefined
      ? this.langue.t('erreur.maximum', { max: bornes.max })
      : this.langue.t('erreur.longueur', { min: bornes.min, max: bornes.max });
  }

  protected decrit(champ: Champ, aide = true): string | null {
    const ids = [aide ? `${champ}-aide` : null, this.erreur(champ) ? `${champ}-erreur` : null].filter((id) => id !== null);
    return ids.length > 0 ? ids.join(' ') : null;
  }

  protected libelle(cle: string): string {
    return this.langue.t(cle as CleTexte);
  }

  private traiterErreur(erreur: HttpErrorResponse): void {
    this.envoi.set(false);
    const probleme = lireProbleme(erreur);
    if (probleme.statut === 401) {
      this.alerte.set('session');
      return;
    }
    const champs = probleme.champs.filter((champ): champ is Champ => ORDRE.includes(champ as Champ));
    if (probleme.statut !== 400 || champs.length === 0) {
      this.alerte.set('panne');
      return;
    }
    const message: CleTexte = probleme.titre === 'coordonnées interdites' ? 'erreur.coordonnees' : 'erreur.invalide';
    this.erreursServeur.set(Object.fromEntries(champs.map((champ) => [champ, message])));
    this.montrerResume();
  }

  private montrerResume(): void {
    const erreurs = ORDRE.map((champ) => ({ champ, message: this.erreur(champ) }))
      .filter((e): e is { champ: Champ; message: string } => e.message !== null)
      .map(({ champ, message }) => ({ champ, message, ancre: champ === 'type' ? 'type-ECHANGE' : champ }));
    this.resume.set(erreurs);
    afterNextRender(() => this.resumeErreurs()?.nativeElement.focus(), { injector: this.injector });
  }
}
