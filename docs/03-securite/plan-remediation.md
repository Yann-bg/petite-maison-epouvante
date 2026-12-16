# Plan de remédiation

> À rédiger après l'[analyse](analyse-v1.md). Chaque recommandation est **justifiée** par une vulnérabilité ou une mesure.

| Priorité | Vulnérabilité (ID) | Recommandation | Justification | Effort | Échéance | Indicateur de succès |
|---|---|---|---|---|---|---|
| À évaluer | Jeton d'accès utilisable par un script injecté pendant la session ([ADR 007](../decisions/007-session-navigateur.md)) | *Backend for Frontend* : jetons gardés côté serveur, cookie de session `HttpOnly`, `SameSite=Strict` | Risque résiduel de l'option retenue ; CSP à nonce déjà en place | Moyen (service à écrire et exploiter) | Si des données plus sensibles sont traitées | Aucun jeton lisible dans le navigateur (test) |
