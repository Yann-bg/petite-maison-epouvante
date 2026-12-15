# Indicateurs de qualité

Référentiel : **ISO/IEC 25010:2023**. Ses 9 caractéristiques : adéquation fonctionnelle, efficacité de performance, compatibilité, capacité d'interaction, fiabilité, sécurité, maintenabilité, flexibilité, sûreté.

La consigne demande 4 indicateurs. Chacun a une **définition précise**, un **seuil**, un **outil de mesure automatique** et une **action prévue s'il est dépassé**.

> Brouillon : seuils et justifications à confirmer quand les premières mesures existeront.

## Exigences prioritaires dans le contexte

| Exigence du contexte | Caractéristique ISO 25010 |
|---|---|
| « La sécurité est une contrainte forte » (plateforme commerciale, paiements, données personnelles) | Sécurité |
| Pics de trafic : festival annuel, sortie d'un numéro du fanzine, figurines Evil Ed exclusives | Efficacité de performance, fiabilité |
| v2 (enchères, diffusion Evil Ed) et v3 (projections du festival) déjà prévues ; équipe réduite avec 2 alternants | Maintenabilité, flexibilité |
| Interface fluide et conforme RGAA | Capacité d'interaction (accessibilité) |

## Les 4 indicateurs

### I1 : Quality Gate de maintenabilité sur le nouveau code

| | |
|---|---|
| Caractéristiques | Maintenabilité (modularité, testabilité, analysabilité), fiabilité |
| Mesures | Couverture des tests ≥ **80 %** ; duplication ≤ **3 %** ; note de maintenabilité **A** (ratio de dette technique ≤ 5 %) ; 0 bug nouveau |
| Outil | SonarQube Cloud (couverture JaCoCo et Vitest) |
| Fréquence | À chaque pull request |
| Action si dépassé | La pull request ne peut pas être fusionnée |

### I2 : Exposition aux vulnérabilités

| | |
|---|---|
| Caractéristiques | Sécurité (confidentialité, intégrité, authenticité, résistance) |
| Mesures | **0** vulnérabilité CRITICAL ou HIGH corrigible dans les dépendances et les images ; 0 secret dans l'historique ; 0 alerte ZAP « High » ; délai de correction d'une CVE critique ≤ **7 jours** |
| Outils | Trivy (dépendances, images, IaC), Gitleaks, CodeQL, OWASP ZAP |
| Fréquence | À chaque pull request **et** chaque semaine (les nouvelles CVE paraissent sans changement de code) |
| Action si dépassé | Blocage de la livraison, ticket de correction prioritaire |

### I3 : Performance sous charge (SLO)

| | |
|---|---|
| Caractéristiques | Efficacité de performance (temps de réponse, capacité), fiabilité (disponibilité) |
| Mesures | Latence **p95 < 500 ms** sur la consultation et la publication d'annonces ; taux d'erreur **< 1 %** pour N utilisateurs simultanés (N fixé selon le trafic estimé pendant le festival) |
| Outils | k6 (seuils `thresholds` : le test échoue si le SLO n'est pas tenu) ; Prometheus et Grafana en continu |
| Fréquence | Avant chaque mise en production, et en continu par les alertes Prometheus |
| Action si dépassé | Analyse des traces (OpenTelemetry), optimisation ou mise à l'échelle (HPA) |

### I4 : Fiabilité de la livraison (métriques DORA)

| | |
|---|---|
| Caractéristiques | Fiabilité (maturité, récupérabilité), maintenabilité (modifiabilité) |
| Mesures | **Taux d'échec des changements** < 15 % ; **MTTR** < 1 h ; délai de mise en production (lead time) < 1 jour |
| Outils | Historique GitHub Actions et Argo CD (déploiements, retours arrière) |
| Fréquence | Bilan à chaque sprint |
| Action si dépassé | Rétrospective, renforcement des tests concernés |

## Prévention de la dette technique

*À rédiger. Points à développer :*

- **I1** bloque la dette *à son entrée*. Une Quality Gate appliquée au **nouveau code** (approche « Clean as You Code ») empêche la dette de grossir sans imposer de réécrire l'existant.
- **I2** évite la **dette de sécurité**, celle des dépendances obsolètes qui s'accumulent sans bruit. Le scan hebdomadaire la fait apparaître, même sans changement de code.
- **I3** détecte la **dette de performance**, une dégradation progressive invisible en test unitaire. La comparer d'une version à l'autre montre la tendance.
- **I4** est l'indicateur final : une dette qui s'accumule se voit dans un taux d'échec qui monte et un lead time qui s'allonge.
- Tendance suivie dans le temps (tableau de bord), et non une valeur isolée ; budget de dette (par exemple 20 % de chaque sprint consacré au remboursement).
