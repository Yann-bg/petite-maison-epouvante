# Contrats entre services

Les services ne partagent aucun code. Leur seul couplage est le **contrat des événements** qu'ils s'échangent. Ce dossier en est la source unique : un exemple de référence par type et par version d'événement.

| Contrat | Producteur | Consommateur | Description |
|---|---|---|---|
| [`annonce.publiee/v1.json`](annonce.publiee/v1.json) | troc | notification | [README du troc](../services/troc/README.md#événement-annoncepubliee) |

## Vérification des deux côtés

| Côté | Test | Ce qui casse le build |
|---|---|---|
| Producteur | `services/troc` : `PublicationAnnonceIT` lit le message **réellement écrit dans Kafka** et le compare à l'exemple | un champ ajouté, retiré, renommé ou de type différent |
| Consommateur | `services/notification` : `ContratAnnoncePublieeTest` fait lire l'exemple par `LecteurEvenement` | un champ du contrat que le consommateur ne sait plus lire |

Toute modification de ce dossier relance la CI **des deux services**, même si leur code n'a pas changé (détection dans `.github/workflows/pipeline.yml`). C'est ce qui permet de ne reconstruire que les services modifiés sans risquer qu'un producteur et un consommateur divergent.

## Faire évoluer un contrat

- **Évolution compatible** (ajout d'un champ facultatif) : mettre à jour l'exemple dans la même PR que le producteur. Le consommateur l'ignore (lecteur tolérant) et sa CI le prouve.
- **Évolution incompatible** : créer `v2.json`. Le producteur publie les deux versions tant qu'un consommateur lit la version 1.
