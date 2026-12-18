-- Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
-- -----------------------------------------------------------------------------
-- Projet Vélib : base "velib", alimentée par Kafka Connect (connecteur JDBC sink)
-- -----------------------------------------------------------------------------

-- Compte du connecteur : propriétaire de la base, il peut créer et modifier la table
CREATE ROLE velib_app LOGIN PASSWORD 'velib_mdp';
-- Compte de Grafana : lecture seule
CREATE ROLE velib_lecteur LOGIN PASSWORD 'lecteur_mdp';
CREATE DATABASE velib OWNER velib_app;

\connect velib

-- La table est créée à l'avance pour maîtriser les types et la clé primaire.
-- Le connecteur (schema.evolution=basic) ajoutera les colonnes d'une nouvelle
-- version du schéma Avro.
CREATE TABLE velib_etat (
    contract_name          TEXT        NOT NULL,
    number                 INTEGER     NOT NULL,
    name                   TEXT,
    address                TEXT,
    latitude               DOUBLE PRECISION,
    longitude              DOUBLE PRECISION,
    banking                BOOLEAN,
    bike_stands            INTEGER,
    available_bikes        INTEGER,
    available_bike_stands  INTEGER,
    status                 TEXT,
    last_update            TIMESTAMP,
    PRIMARY KEY (contract_name, number)    -- une ligne par station : mise à jour (upsert)
);
ALTER TABLE velib_etat OWNER TO velib_app;

GRANT CONNECT ON DATABASE velib TO velib_lecteur;
GRANT USAGE ON SCHEMA public TO velib_lecteur;
GRANT SELECT ON velib_etat TO velib_lecteur;
