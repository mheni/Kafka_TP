// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier08;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Lecture et écriture des commandes JSON avec Jackson. */
public final class Json {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private Json() { }

    /** Décode une commande ; renvoie null si le message est illisible ou n'a pas de montant. */
    public static ObjectNode lire(String texte) {
        try {
            JsonNode noeud = MAPPER.readTree(texte);
            if (noeud instanceof ObjectNode commande && commande.path("montant").isNumber()) {
                return commande;
            }
        } catch (Exception e) {
            // message illisible : ignoré
        }
        return null;
    }

    /** Le montant d'une commande (0 si elle est illisible). */
    public static double montant(String texte) {
        ObjectNode commande = lire(texte);
        return commande == null ? 0.0 : commande.path("montant").asDouble();
    }

    public static String ecrire(JsonNode noeud) {
        try {
            return MAPPER.writeValueAsString(noeud);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
