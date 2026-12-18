-- Annonces de troc. Les contraintes doublent la validation applicative :
-- aucune donnée hors règles métier ne peut être écrite, même par un script ou un bug.
create table annonce (
    id            uuid         primary key,
    auteur        varchar(255) not null,
    titre         varchar(80)  not null check (char_length(titre) between 5 and 80),
    description   varchar(2000) not null check (char_length(description) between 20 and 2000),
    type          varchar(16)  not null check (type in ('ECHANGE', 'DON')),
    categorie     varchar(32)  not null check (categorie in ('FIGURINES', 'FILMS', 'BD_COMICS', 'JEUX_DE_SOCIETE',
                                                             'FANZINE', 'AFFICHES', 'GOODIES', 'LIVRES')),
    etat          varchar(16)  not null check (etat in ('NEUF', 'TRES_BON', 'BON', 'USAGE')),
    contrepartie  varchar(200),
    statut        varchar(16)  not null check (statut in ('A_VERIFIER', 'PUBLIEE', 'REFUSEE', 'RETIREE')),
    cree_le       timestamptz  not null,
    publiee_le    timestamptz,
    version       bigint       not null default 0,
    constraint contrepartie_reservee_aux_echanges check (contrepartie is null or type = 'ECHANGE'),
    constraint annonce_publiee_datee check (statut <> 'PUBLIEE' or publiee_le is not null)
);

comment on column annonce.auteur is 'Identifiant Keycloak (sub) du membre ; jamais exposé par l''API publique';

-- Consultation publique (US-01) : index partiels, limités aux annonces publiées, triés comme la requête
create index annonce_publiees_idx on annonce (publiee_le desc, id) where statut = 'PUBLIEE';
create index annonce_publiees_categorie_idx on annonce (categorie, publiee_le desc, id) where statut = 'PUBLIEE';
