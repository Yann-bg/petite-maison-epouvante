# Exigences reformulées

Source : contexte « La Petite Maison de l'Épouvante » (V1 du 06/03/2025). Les exigences marquées *ajout* ne figurent pas dans le contexte. Elles sont ajoutées par le Lead Developer, comme le sujet l'autorise, sans contredire le contexte.

Priorités (MoSCoW) pour la v1 : **M**ust, **S**hould, **C**ould, **W**on't (version ultérieure).

## Acteurs

| Acteur | Description |
|---|---|
| Internaute | Visiteur non authentifié : consulte news, articles, catalogue et annonces de troc |
| Membre | Utilisateur inscrit et authentifié : achète, s'abonne, propose et recherche des goodies, discute |
| Abonné | Membre ayant un abonnement au fanzine (papier et/ou numérique) |
| Modérateur | Membre de l'équipe qui contrôle l'espace communautaire |
| Équipe PME | Gestion du catalogue, des commandes et des contenus (back-office) |

## Exigences fonctionnelles

| ID | Exigence | Priorité | POC |
|---|---|---|---|
| EF-01 | Vendre en ligne les produits des magasins (figurines, jeux, Blu-ray, BD), avec un stock synchronisé avec les magasins | M | — |
| EF-02 | Vendre en exclusivité en ligne les figurines Evil Ed | M | — |
| EF-03 | Vendre les numéros numériques du fanzine, lisibles dans une liseuse intégrée à l'espace membre | M | — |
| EF-04 | Souscrire et renouveler un abonnement au fanzine (papier, numérique) | M | — |
| EF-05 | Recommander des produits selon les recherches et les achats | S | — |
| EF-06 | **Proposer un goodie à échanger ou à donner** | M | ✅ |
| EF-07 | **Lister les goodies recherchés** | S | — |
| EF-08 | **Notifier automatiquement les membres dont les centres d'intérêt correspondent à un article proposé** | M | ✅ |
| EF-09 | Notifier aussi selon le comportement de navigation | C | — |
| EF-10 | **Modérer l'espace communautaire : contrôle automatique, puis manuel si nécessaire** | M | ✅ |
| EF-11 | **Régler ses centres d'intérêt**, ses notifications et ses recommandations | M | ✅ (centres d'intérêt) |
| EF-12 | Discuter entre passionnés par chat | S | — |
| EF-13 | Suivre ses commandes et consulter l'historique de ses achats | M | — |
| EF-14 | Publier des news et des articles de fond accessibles à tous | S | — |
| EF-15 | **Consulter les annonces de troc sans être authentifié** (*ajout*) | M | ✅ |
| EF-16 | Système d'enchères | W (v2) | — |
| EF-17 | Diffusion des productions Evil Ed | W (v2) | — |
| EF-18 | Projection en ligne des films du festival (places limitées, horaires fixes) | W (v3) | — |

## Exigences non fonctionnelles

Rattachées aux caractéristiques ISO/IEC 25010:2023 et aux [indicateurs](../01-processus/indicateurs.md).

| ID | Exigence | ISO 25010 | Source | Vérification |
|---|---|---|---|---|
| ENF-01 | Authentification centralisée (OIDC), autorisations par rôle, données chiffrées en transit (TLS 1.2 minimum) | Sécurité | Contexte : « contrainte forte » | Tests 401/403, scan TLS, I2 |
| ENF-02 | Aucune coordonnée personnelle (e-mail, téléphone, lien) dans les annonces publiques | Sécurité (confidentialité) | *ajout* : protection des membres, RGPD | Tests d'acceptation US-02 |
| ENF-03 | Hébergement dans l'Union européenne, conformité RGPD | Sécurité, conformité | Contexte | Choix de l'hébergeur |
| ENF-04 | Latence p95 < 500 ms et erreurs < 1 % pendant les pics de trafic (festival, sortie d'un numéro) | Efficacité de performance | *ajout* : pics prévisibles | k6, I3 |
| ENF-05 | Aucune perte de notification en cas d'indisponibilité temporaire d'un service | Fiabilité (tolérance aux pannes) | *ajout* | Test d'intégration avec arrêt du consommateur |
| ENF-06 | Ajouter un domaine (enchères, diffusion) sans modifier les domaines existants | Maintenabilité (modularité), flexibilité | Contexte : v2 et v3 | Architecture par événements, ADR |
| ENF-07 | Interface conforme au RGAA 4.1, en français et en anglais (magasin de Londres) | Capacité d'interaction (accessibilité) | Contexte (RGAA) ; *ajout* (anglais) | Audit automatisé (axe), revue manuelle |
| ENF-08 | Remplacer les échanges manuels de fichiers CSV par des intégrations automatisées avec le SI existant | Compatibilité (interopérabilité) | Contexte : « échanges manuels via tableurs csv » | Hors POC |
| ENF-09 | Chaque requête est traçable de bout en bout | Maintenabilité (analysabilité) | *ajout* | Traces OpenTelemetry |

## Périmètre du POC

Le POC implémente un parcours métier complet du **troc communautaire** :

> Un membre propose un goodie → la plateforme le contrôle automatiquement → l'annonce est publiée → les membres intéressés par cette catégorie sont notifiés.

Ce parcours couvre les exigences EF-06, EF-08, EF-10, EF-11 et EF-15. Il met à l'épreuve les choix structurants de la plateforme : authentification et rôles, découplage par événements, base de données par service, observabilité, et sécurité du cluster jusqu'à la chaîne de livraison.

**Hors POC** : paiement, catalogue marchand, liseuse, chat, recommandations, photos des annonces, envoi d'e-mails. Les notifications sont consultables dans l'espace membre.

Détail du parcours : [backlog.md](backlog.md).
