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
- ✅ **Projets : refus mesuré.** Au premier déploiement, Argo CD a refusé le chart cert-manager : `namespace kube-system is not permitted in project 'plateforme'`. Le chart y plaçait par défaut les droits de son élection de leader. La correction garde le projet fermé : l'élection se fait dans le namespace `cert-manager` ([valeurs](../../k8s/argocd/valeurs/cert-manager.yaml)). L'installation par `helm` n'avait rien signalé.
- ✅ **Dérive annulée (`selfHeal`), mesuré le 17/12/2026** :
  - une ConfigMap modifiée à la main (`KAFKA_SERVEURS` du troc) est rétablie en 1 s ;
  - une NetworkPolicy supprimée (`refus-par-defaut`) est recréée en moins d'une seconde.
- ✅ **L'ordre des vagues a révélé un défaut** que l'installation manuelle masquait. Les NetworkPolicies (vague 2) précèdent maintenant Kafka (vague 3), alors qu'avec Strimzi 1.4, les nœuds Kafka et Extra Metrics lisent un Secret par l'API Kubernetes au démarrage. La sortie bloquée arrêtait Kafka (`Failed to retrieve Secret`), et troc et notification attendaient les secrets Kafka. Elle est désormais ouverte à ces seuls pods ([reseau.yaml](../../k8s/securite/reseau.yaml)).
- ✅ **Déploiement complet sans intervention, mesuré le 17/12/2026** sur un cluster supprimé puis recréé, révision `dev` après fusion des corrections (`minikube delete -p pme`, puis `REVISION=dev bash k8s/minikube.sh`). Temps comptés depuis le lancement du script, relevés environ toutes les 20 s :

  | Étape | Temps |
  |---|---|
  | Fin du script : cluster, images, installation d'Argo CD | 200 s |
  | 8 Applications *Synced* et *Healthy* | environ 615 s |
  | Import du realm terminé (Job `PostSync`) | environ 723 s |

  Ensuite, `verifier.sh` donne **35 PASS, 0 FAIL** ([rapport](../../k8s/resultats/verification-20261217-115326.txt)). Un nouveau cluster est donc opérationnel en une douzaine de minutes, à partir du dépôt seul et du secret `keycloak-admin`, que le script crée.
- ⚠️ **Particularité de Minikube** : sans `minikube tunnel`, le Service `LoadBalancer` de Traefik n'a pas d'adresse externe. Argo CD le jugeait donc « Progressing » sans fin, ce qui bloquait les vagues 2 et 3. Une règle de santé propre au POC le juge sain, avec un message qui l'explique ([valeurs d'Argo CD](../../k8s/argocd/valeurs/argocd.yaml)). L'accès réel est vérifié par les contrôles C de `verifier.sh`.
- ⚠️ Argo CD est un composant de plus à exploiter et à mettre à jour (chart versionné dans `minikube.sh`). Son compte `admin` initial doit être remplacé hors du POC.
- ⚠️ Les secrets ne sont pas dans le dépôt : l'opérateur les génère, ou ils sont créés une fois à la main (`keycloak-admin`). Une reconstruction complète du cluster crée donc de nouveaux secrets. Une solution de secrets chiffrés (Sealed Secrets ou External Secrets) serait nécessaire en production.
- ⚠️ Tant que les images ne sont pas publiées par la CI (étape 2 du pipeline), elles sont construites sur le poste et chargées dans Minikube. La chaîne n'est donc pas encore entièrement tirée du dépôt.
