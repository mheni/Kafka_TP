// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.projet;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/** Projet Vélib - Éléments communs : connexion, noms des topics, lecture des stations. */
public final class Commun {

    public static final String BOOTSTRAP = env("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292");
    public static final String REGISTRY_URL = env("REGISTRY_URL", "http://localhost:8081");

    // Les topics du projet (créés par scripts/01_creer_topics.sh)
    public static final String STATIONS = "velib-stations";               // état des stations, JSON (10 partitions)
    public static final String STATIONS_AVRO = "velib-stations-avro";     // le même état, en Avro (jalon 4)
    public static final String STATIONS_VIDES = "velib-stations-vides";   // événements vide / disponible (jalon 3)
    public static final String INDICATEURS = "velib-indicateurs-villes";  // indicateurs par ville, compacté (jalon 5)
    public static final String ERREURS = "velib-erreurs";                 // messages invalides (dead letter topic)

    private static final String[] CHAMPS_OBLIGATOIRES =
            {"number", "contract_name", "available_bikes", "available_bike_stands", "bike_stands"};

    public static final ObjectMapper JSON = new ObjectMapper();

    private Commun() { }

    /**
     * Configuration de connexion. Si KAFKA_USER est défini, connexion au cluster sécurisé de
     * l'atelier 10 (SASL_SSL + SCRAM-SHA-512).
     */
    public static Properties configuration() {
        Properties props = new Properties();
        props.put("bootstrap.servers", BOOTSTRAP);
        String utilisateur = System.getenv("KAFKA_USER");
        if (utilisateur != null && !utilisateur.isBlank()) {
            props.put("security.protocol", "SASL_SSL");
            props.put("sasl.mechanism", "SCRAM-SHA-512");
            props.put("sasl.jaas.config", "org.apache.kafka.common.security.scram.ScramLoginModule required "
                    + "username=\"" + utilisateur + "\" password=\"" + env("KAFKA_PASSWORD", "") + "\";");
            props.put("ssl.truststore.type", "PKCS12");
            props.put("ssl.truststore.location",
                    env("KAFKA_TRUSTSTORE", System.getProperty("user.home") + "/kafka-securite/certs/truststore.p12"));
            props.put("ssl.truststore.password", env("KAFKA_TRUSTSTORE_PASSWORD", "formation-ssl"));
        }
        return props;
    }

    /** Clé d'une station : le numéro n'est unique que dans une ville, d'où "ville-numéro". */
    public static String cle(JsonNode station) {
        return station.path("contract_name").asText().toLowerCase() + "-" + station.path("number").asInt();
    }

    /** Décode une station JSON ; lève IllegalArgumentException si elle est invalide. */
    public static ObjectNode lireStation(String texte) {
        JsonNode noeud;
        try {
            noeud = JSON.readTree(texte);
        } catch (IOException | RuntimeException e) {
            throw new IllegalArgumentException("JSON illisible");
        }
        if (!(noeud instanceof ObjectNode station)) {
            throw new IllegalArgumentException("une station doit être un objet JSON");
        }
        for (String champ : CHAMPS_OBLIGATOIRES) {
            if (!station.has(champ)) {
                throw new IllegalArgumentException("champ manquant : " + champ);
            }
        }
        return station;
    }

    /** Décode un objet JSON quelconque (déjà validé). */
    public static ObjectNode lireObjet(String texte) {
        try {
            return (ObjectNode) JSON.readTree(texte);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Une station ouverte sans aucun vélo disponible. */
    public static boolean estVide(JsonNode station) {
        return "OPEN".equals(station.path("status").asText("OPEN")) && station.path("available_bikes").asInt() == 0;
    }

    /** Lit un fichier du classpath (src/main/resources). */
    public static String ressource(String chemin) {
        try (InputStream in = Commun.class.getClassLoader().getResourceAsStream(chemin)) {
            if (in == null) {
                throw new IllegalStateException("Ressource introuvable : " + chemin);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static String env(String nom, String defaut) {
        String valeur = System.getenv(nom);
        return valeur == null || valeur.isBlank() ? defaut : valeur;
    }
}
