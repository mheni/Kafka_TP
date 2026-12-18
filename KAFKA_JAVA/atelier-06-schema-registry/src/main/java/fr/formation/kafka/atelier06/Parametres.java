// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier06;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Réglages et outils communs aux programmes de l'atelier 6. */
final class Parametres {

    static final String BOOTSTRAP = System.getenv().getOrDefault(
            "KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292");
    static final String REGISTRY_URL = System.getenv().getOrDefault(
            "SCHEMA_REGISTRY_URL", "http://localhost:8081");
    static final String TOPIC = "commandes-avro";
    /** Le sujet du schéma des valeurs du topic : stratégie par défaut "<topic>-value". */
    static final String SUJET = TOPIC + "-value";

    private Parametres() {
    }

    /** Lit un fichier de schéma .avsc rangé dans src/main/resources/schemas/. */
    static String lireSchema(String nom) throws IOException {
        try (InputStream in = Parametres.class.getResourceAsStream("/schemas/" + nom)) {
            if (in == null) {
                throw new IOException("Schéma introuvable : " + nom);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
