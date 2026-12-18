# ADR 006 : consommation des événements, idempotence et topic de rebut

- **Statut** : acceptée
- **Date** : 2026-12-16
- **Liée à** : [ADR 003](003-evenements-outbox.md) (publication « au moins une fois »), [ADR 004](004-kafka-strimzi.md) (Kafka, Strimzi)

## Contexte

Le service notification consomme `annonce.publiee`. Trois situations doivent être traitées sans perdre de notification (ENF-05) ni en créer en double :

1. **Doublon.** Le relais de l'outbox garantit « au moins une fois » ([ADR 003](003-evenements-outbox.md)) : un même événement peut arriver deux fois. Un rééquilibrage du groupe de consommateurs peut aussi faire relire un message.
2. **Erreur passagère.** La base du service est indisponible quelques secondes ou quelques minutes.
3. **Message empoisonné.** Un message ne respecte pas le contrat : JSON illisible, version inconnue, champ manquant ou trop long. Le traiter échouera à chaque essai.

Kafka conserve l'ordre par partition. Le consommateur ne peut donc pas sauter un message pour passer au suivant sans le perdre définitivement.

## Options étudiées

| Situation | Option A | Option B | Option C |
|---|---|---|---|
| Doublon | Validation automatique de l'offset (`enable.auto.commit`) | Transactions Kafka (*exactly-once*) | **Table des événements traités, dans la transaction métier** |
| Erreur passagère | Abandon après N essais | **Nouvel essai sans limite, délai croissant** | Mise en pause manuelle par un opérateur |
| Message empoisonné | Nouvel essai sans limite (partition bloquée) | Ignorer et journaliser | **Topic de rebut `annonce.publiee.dlt`** |

- L'**auto-commit** valide l'offset sur une horloge, indépendamment du traitement : un arrêt au mauvais moment perd le message ou le rejoue.
- Les **transactions Kafka** ne couvrent que Kafka. L'écriture dans PostgreSQL reste hors transaction, donc le doublon demeure possible.
- **Abandonner après N essais** pendant une panne de base transformerait une panne de quelques minutes en notifications perdues.
- **Ignorer** un message empoisonné le fait disparaître sans recours.

## Décision

1. **Idempotence par la base.** L'identifiant de l'événement (`id-evenement`) est inséré dans `evenement_traite` (`ON CONFLICT DO NOTHING`). L'insertion a lieu dans la même transaction que la création des notifications. Si la ligne existe déjà, l'événement est ignoré. Seconde barrière : la contrainte d'unicité (destinataire, événement) de la table `notification`.
2. **Offset validé après le traitement**, message par message (`ack-mode: record`). Un arrêt pendant le traitement fait relire le message, et l'idempotence rend cette relecture sans effet.
3. **Lecture depuis le début** pour un groupe nouveau (`auto.offset.reset=earliest`). Combinée à la rétention de 7 jours, elle garantit qu'un premier déploiement ou des offsets expirés ne perdent rien.
4. **Erreurs classées en deux familles** (`DefaultErrorHandler` de Spring Kafka) :
   - **définitive** (`EvenementInvalideException`, violation de contrainte) : aucun nouvel essai. Le message est copié dans `annonce.publiee.dlt`, avec sa cause et sa position d'origine en en-têtes, et la partition continue ;
   - **passagère** (toute autre erreur) : nouvel essai sans limite, avec un délai doublé de 1 s à 30 s. Le message reste en tête de sa partition.
5. **Frontière de confiance.** `LecteurEvenement` vérifie tout ce qu'exige le schéma de la base (champs, longueurs). Un message accepté peut toujours être enregistré, donc une erreur de contrainte ne peut pas bloquer une partition.
6. **Visibilité.** Chaque essai échoué incrémente `notification_evenements_echecs_total` et écrit un journal WARN. Chaque rejet incrémente `notification_evenements_recus_total{resultat="rejete"}`. Aucun journal ne recopie le contenu d'un message.

## Conséquences

- ✅ Aucune perte : un message n'est jamais sauté. Il est traité, ou copié au rebut puis validé.
- ✅ Aucun doublon visible du membre, prouvé par un test d'acceptation qui envoie deux fois le même événement.
- ✅ Un message empoisonné ne retarde pas les suivants. Le test d'intégration place un message illisible juste devant un message valide, sur la même partition.
- ✅ Panne de base testée : le nom de la table est retiré pendant 2 s. Le test vérifie les essais comptés, l'absence de rebut, puis le traitement au rétablissement.
- ⚠️ La table `evenement_traite` grossit. Elle est purgée chaque nuit au-delà de 30 jours, ce qui dépasse largement la rétention Kafka (7 jours) au-delà de laquelle un message ne peut plus revenir.
- ⚠️ Pendant une panne longue de la base, la partition attend. C'est voulu, mais il faut le voir : une alerte Prometheus sur la croissance de `notification_evenements_echecs_total` et sur le retard du groupe (*consumer lag*) est prévue dans l'observabilité.
- ⚠️ Le topic de rebut doit être surveillé et traité à la main : correction du producteur, puis rejeu si nécessaire. Il est déclaré par un `KafkaTopic` Strimzi, et le `KafkaUser` du service n'a que le droit d'y écrire.
