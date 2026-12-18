-- Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
-- =============================================================================
-- 01_creer_base.sql — Base "boutique" pour l'atelier 5
-- À exécuter en tant que superutilisateur PostgreSQL :
--     sudo -u postgres psql -f sql/01_creer_base.sql
-- =============================================================================

-- 1. Deux utilisateurs (rôles), chacun avec le minimum de droits :
--    - boutique_app : l'application, propriétaire de la base, qui écrit les commandes
--    - debezium     : le connecteur Kafka, qui LIT les changements (droit REPLICATION)
CREATE ROLE boutique_app WITH LOGIN PASSWORD 'app_mdp';
CREATE ROLE debezium     WITH LOGIN REPLICATION PASSWORD 'dbz_mdp';

-- 2. La base de données, dont boutique_app est propriétaire
CREATE DATABASE boutique OWNER boutique_app;

-- 3. On se connecte à la nouvelle base (commande propre à psql)
\connect boutique

-- 4. La table des commandes
CREATE TABLE commandes (
    id       SERIAL PRIMARY KEY,                    -- numéro attribué automatiquement
    client   VARCHAR(50)    NOT NULL,
    produit  VARCHAR(100)   NOT NULL,
    montant  NUMERIC(10, 2) NOT NULL,               -- 10 chiffres dont 2 après la virgule
    statut   VARCHAR(20)    NOT NULL DEFAULT 'NOUVELLE',
    cree_le  TIMESTAMPTZ    NOT NULL DEFAULT now()  -- date et heure avec fuseau
);
ALTER TABLE commandes OWNER TO boutique_app;

-- 5. REPLICA IDENTITY FULL : lors d'une modification ou d'une suppression, PostgreSQL
--    écrit dans son journal TOUTES les anciennes valeurs de la ligne (et pas seulement
--    la clé primaire). Debezium pourra ainsi remplir le champ "before" des événements.
ALTER TABLE commandes REPLICA IDENTITY FULL;

-- 6. Droits de lecture pour debezium (nécessaires pour la copie initiale, le "snapshot")
GRANT CONNECT ON DATABASE boutique TO debezium;
GRANT USAGE ON SCHEMA public TO debezium;
GRANT SELECT ON commandes TO debezium;

-- 7. La publication : la liste des tables dont les changements sont diffusés par la
--    réplication logique. Créée ici par le superutilisateur, le connecteur n'a pas
--    besoin de droits supplémentaires (publication.autocreate.mode=disabled).
CREATE PUBLICATION dbz_publication FOR TABLE commandes;

-- 8. Quelques commandes déjà présentes avant le démarrage du connecteur
INSERT INTO commandes (client, produit, montant) VALUES
    ('alice', 'Vélo de ville',         349.90),
    ('bruno', 'Casque',                 59.00),
    ('chloe', 'Antivol',                24.50);
