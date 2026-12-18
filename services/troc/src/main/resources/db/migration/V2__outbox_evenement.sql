-- Transactional outbox : événements écrits dans la même transaction que le changement métier,
-- puis publiés dans Kafka par le relais (RelaisOutbox).
create table outbox_evenement (
    id              uuid         primary key, -- identifiant de l'événement (en-tête Kafka id-evenement)
    type_evenement  varchar(100) not null,    -- type et topic : annonce.publiee
    cle             varchar(100) not null,    -- clé Kafka : identifiant de l'entité
    charge          jsonb        not null,
    contexte_trace  varchar(512),             -- en-têtes W3C de la requête d'origine
    cree_le         timestamptz  not null,
    publie_le       timestamptz               -- null tant que Kafka n'a pas accusé réception
);

-- Le relais ne lit que les événements en attente : index partiel, minuscule en régime normal
create index outbox_en_attente_idx on outbox_evenement (cree_le, id) where publie_le is null;
