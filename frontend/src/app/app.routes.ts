import { Routes } from '@angular/router';

import { connexionRequise, moderateurRequis } from './auth/gardes';

/** Chaque page est chargée à la demande ; title est une clé de traduction (TitreTraduit). */
export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'annonces' },
  { path: 'annonces', title: 'titre.annonces', loadComponent: () => import('./annonces/annonces-page').then((m) => m.AnnoncesPage) },
  { path: 'annonces/:id', title: 'titre.annonce', loadComponent: () => import('./annonces/annonce-page').then((m) => m.AnnoncePage) },
  {
    path: 'proposer',
    title: 'titre.proposer',
    canActivate: [connexionRequise],
    loadComponent: () => import('./proposer/proposer-page').then((m) => m.ProposerPage),
  },
  {
    path: 'centres-interet',
    title: 'titre.centres',
    canActivate: [connexionRequise],
    loadComponent: () => import('./notifications/centres-page').then((m) => m.CentresPage),
  },
  {
    path: 'notifications',
    title: 'titre.notifications',
    canActivate: [connexionRequise],
    loadComponent: () => import('./notifications/notifications-page').then((m) => m.NotificationsPage),
  },
  {
    path: 'moderation',
    title: 'titre.moderation',
    canActivate: [moderateurRequis],
    loadComponent: () => import('./moderation/moderation-page').then((m) => m.ModerationPage),
  },
  { path: 'acces-refuse', title: 'titre.refuse', loadComponent: () => import('./pages/pages-simples').then((m) => m.AccesRefusePage) },
  { path: '**', title: 'titre.introuvable', loadComponent: () => import('./pages/pages-simples').then((m) => m.IntrouvablePage) },
];
