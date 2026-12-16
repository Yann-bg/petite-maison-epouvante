-- US-04 : décision d'un modérateur sur une annonce A_VERIFIER (validation ou refus motivé).
-- Qui a décidé et quand : traçabilité des décisions de modération, sans journal séparé.
alter table annonce
    add column moderee_par  varchar(255),
    add column moderee_le   timestamptz,
    add column motif_refus  varchar(500);

comment on column annonce.moderee_par is 'Identifiant Keycloak (sub) du modérateur ; jamais exposé par l''API';

-- Les contraintes doublent les règles du domaine (Annonce.valider, Annonce.refuser)
alter table annonce
    -- un refus est toujours motivé, et seul un refus porte un motif
    add constraint refus_motive check ((statut = 'REFUSEE') = (motif_refus is not null)),
    -- une décision est complète (modérateur et date) ou absente
    add constraint decision_complete check ((moderee_par is null) = (moderee_le is null)),
    -- un refus vient toujours d'un modérateur ; la modération automatique ne refuse pas
    add constraint refus_par_un_moderateur check (statut <> 'REFUSEE' or moderee_par is not null),
    -- séparation des tâches : un modérateur ne traite pas sa propre annonce
    add constraint pas_d_auto_moderation check (moderee_par is null or moderee_par <> auteur);

-- File de modération : index partiel, limité aux annonces à vérifier, trié comme la requête (plus anciennes d'abord)
create index annonce_a_verifier_idx on annonce (cree_le, id) where statut = 'A_VERIFIER';
