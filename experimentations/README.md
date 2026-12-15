# Expérimentations en bac à sable

La consigne demande de tester les **technologies-plateformes** critiques avant le développement et d'en rédiger le protocole. Une expérimentation peut aussi conduire à **rejeter** une technologie.

Ne comptent **pas** comme expérimentation : tester un langage, l'appel REST entre front et back, des tests unitaires lancés en local, ou l'usage d'un framework (MVC, ORM).

| # | Expérimentation | Question posée | Décision |
|---|---|---|---|
| 01 | [Kafka sur Kubernetes avec Strimzi](01-kafka.md) | Kafka sécurisé (TLS, SCRAM, ACL) garantit-il zéro perte, même en cas de panne d'un broker ? | ✅ Adopté (10/10 scénarios, [ADR 004](../docs/decisions/004-kafka-strimzi.md)) |
| 02 | [cert-manager et TLS sur l'Ingress](02-tls-cert-manager.md) | Peut-on automatiser l'émission et le renouvellement des certificats ? | ⏳ |
| 03 | [Traces distribuées OpenTelemetry](03-opentelemetry.md) | Peut-on suivre une requête de bout en bout, broker compris ? | ⏳ |
| 04 | [Chaîne d'approvisionnement : SBOM, signature, admission (Kyverno)](04-supply-chain.md) *(optionnelle)* | Peut-on refuser au déploiement une image non signée ? | ⏳ |

Modèle commun : [_modele.md](_modele.md).
