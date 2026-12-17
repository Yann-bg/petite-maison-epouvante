# ADR 005 : déploiement GitOps avec Argo CD

- **Statut** : acceptée
- **Date** : 2026-12-16
- **Liée à** : [k8s/](../../k8s/README.md), [CI/CD](../01-processus/cicd.md)

## Contexte

Le cluster contient l'application (3 services, Keycloak, Kafka, 3 bases PostgreSQL) et sa couche de sécurité : TLS, NetworkPolicies, politiques d'admission. Le déploiement doit répondre à quatre besoins :

- **Traçabilité** : savoir ce qui tourne et qui l'a décidé, pour l'indicateur I4 et pour l'audit ;
- **Moindre privilège** : un pipeline compromis ne doit pas pouvoir modifier le cluster ;
- **Résistance à la dérive** : une modification manuelle (`kubectl edit`) ne doit pas rester en place sans que personne le sache ;
- **Retour arrière** simple.

Contraintes : une équipe de 3 personnes, un cluster Minikube local et un dépôt GitHub public.

## Options étudiées

| Critère | CI qui pousse (`kubectl apply` ou `helm` depuis GitHub Actions) | Flux | **Argo CD** |
|---|---|---|---|
| Accès au cluster depuis la CI | ❌ identifiants d'administration stockés dans GitHub | ✅ aucun : le cluster tire depuis le dépôt | ✅ aucun : le cluster tire depuis le dépôt |
| Cluster local (Minikube) joignable | ❌ un runner GitHub ne joint pas un poste | ✅ | ✅ |
| Correction de la dérive | ❌ seulement au prochain déploiement | ✅ | ✅ `selfHeal` |
| Ordre de déploiement (CRD, puis politiques, puis application) | À écrire dans le script | Dépendances entre `Kustomization` | Vagues de synchronisation |
| Interface pour la démonstration et l'exploitation | ❌ | En option (tiers) | ✅ intégrée : état de chaque ressource, historique, écarts |
| Bornage de ce qu'une source peut créer | ❌ | Par compte de service | ✅ projets (`AppProject`) : sources, namespaces et ressources de niveau cluster autorisés |
| Charts Helm officiels avec valeurs versionnées | `helm` dans le script | ✅ `HelmRelease` | ✅ sources multiples (chart et valeurs du dépôt) |

Flux répond aussi aux besoins. Argo CD l'emporte pour la démonstration et l'exploitation par une petite équipe : son interface montre directement l'état synchronisé et l'historique.

## Décision

**Argo CD, branche `main` du dépôt comme seule source du cluster.**

1. Une Application `racine` (motif *app of apps*) est la seule ressource appliquée à la main ([minikube.sh](../../k8s/minikube.sh)). Elle crée le namespace, les projets et une Application par composant.
2. Les vagues imposent l'ordre :
   - vague 1 : opérateurs et Ingress (charts Helm officiels, versions fixées) ;
   - vague 2 : la couche sécurité ;
   - vague 3 : l'application.

   Les politiques d'admission et les NetworkPolicies sont donc actives avant le premier pod applicatif.
3. Synchronisation automatique avec `prune` (une ressource retirée du dépôt est supprimée) et `selfHeal` (une modification manuelle est annulée).
4. Deux projets :
   - `plateforme`, pour les charts, peut créer des ressources de niveau cluster ;
   - `epouvante`, pour l'application et la sécurité, ne peut créer à ce niveau que des namespaces, des `ClusterIssuer` et des politiques Kyverno.
5. La CI n'a aucun identifiant du cluster. Le chemin vers la production est une PR fusionnée dans `main`, après le contrôle « Verdict ».
6. Pour valider une branche avant sa fusion, `REVISION=<branche>` fait suivre cette branche par toutes les Applications, grâce à un correctif de l'Application racine.

## Conséquences

- ✅ La CI ne détient aucun secret du cluster : rien à voler dans GitHub pour le modifier.
- ✅ Les manifestes que lit Argo CD sont contrôlés à chaque PR. Le job « Manifestes Kubernetes » les rend avec les mêmes options qu'Argo CD et leur applique les politiques Kyverno. Trivy analyse l'IaC.
- ✅ La même idée s'applique à la configuration de Keycloak. Un Job lancé après chaque synchronisation réapplique le realm du dépôt, et une modification manuelle est annulée **[F1]**.
- ✅ Retour arrière : annuler le commit (`git revert`) dans `main`.
- ⚠️ **Mesures à faire** :
  - synchronisation complète d'un cluster vierge par Argo CD ;
  - durée de cette synchronisation ;
  - annulation d'un `kubectl edit` par `selfHeal` ;
  - refus d'une ressource hors projet.

  Le cluster vérifié jusqu'ici (35/35, [k8s/](../../k8s/README.md)) a été installé avec `helm` et `kubectl apply`, à partir des mêmes fichiers, car la branche n'était pas encore poussée. Ces mesures seront consignées ici après la fusion de `feat/k8s`.
- ⚠️ Argo CD est un composant de plus à exploiter et à mettre à jour (chart versionné dans `minikube.sh`). Son compte `admin` initial doit être remplacé hors du POC.
- ⚠️ Les secrets ne sont pas dans le dépôt : l'opérateur les génère, ou ils sont créés une fois à la main (`keycloak-admin`). Une reconstruction complète du cluster crée donc de nouveaux secrets. Une solution de secrets chiffrés (Sealed Secrets ou External Secrets) serait nécessaire en production.
- ⚠️ Tant que les images ne sont pas publiées par la CI (étape 2 du pipeline), elles sont construites sur le poste et chargées dans Minikube. La chaîne n'est donc pas encore entièrement tirée du dépôt.
