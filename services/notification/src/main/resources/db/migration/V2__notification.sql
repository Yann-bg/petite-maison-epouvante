-- Notifications (US-06, US-07). Les limites reprennent celles du contrat annonce.publiee, vérifiées aussi
-- par LecteurEvenement : un message accepté par le consommateur respecte toujours ces contraintes.
create table notification (
    id            uuid         primary key,
    destinataire  varchar(255) not null,
    id_evenement  uuid         not null,
    id_annonce    uuid         not null,
    titre         varchar(80)  not null check (char_length(btrim(titre)) > 0),
    categorie     varchar(32)  not null,
    creee_le      timestamptz  not null,
    lue_le        timestamptz,
    -- Seconde barrière contre les doublons, après evenement_traite : un membre, une notification par événement
    constraint notification_unique_par_evenement unique (destinataire, id_evenement)
);

comment on column notification.destinataire is 'Identifiant Keycloak (sub) du membre notifié';
comment on column notification.creee_le is 'Date de publication de l''annonce (survenuLe de l''événement) : ordre stable, même en cas de relecture';

-- Liste d'un membre (US-07), dans l'ordre de la requête : plus récente d'abord
create index notification_destinataire_idx on notification (destinataire, creee_le desc, id desc);

-- Consommateur idempotent (ADR 003) : un identifiant d'événement par ligne, réservé dans la même transaction
-- que la création des notifications. Conservé 30 jours, bien au-delà de la rétention Kafka (7 jours).
create table evenement_traite (
    id_evenement  uuid         primary key,
    traite_le     timestamptz  not null
);

create index evenement_traite_le_idx on evenement_traite (traite_le);
