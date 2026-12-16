-- Centres d'intérêt des membres (US-05). Le membre est identifié par le « sub » de son jeton Keycloak :
-- ce service ne stocke ni nom ni adresse e-mail (minimisation des données).
create table centre_interet (
    membre     varchar(255) not null,
    categorie  varchar(32)  not null check (categorie in ('FIGURINES', 'FILMS', 'BD_COMICS', 'JEUX_DE_SOCIETE',
                                                          'FANZINE', 'AFFICHES', 'GOODIES', 'LIVRES')),
    primary key (membre, categorie)
);

-- Diffusion d'un événement (US-06) : « quels membres suivent cette catégorie ? ». La clé primaire commence
-- par le membre et ne sert pas cette recherche ; cet index la couvre entièrement (index-only scan).
create index centre_interet_categorie_idx on centre_interet (categorie, membre);
