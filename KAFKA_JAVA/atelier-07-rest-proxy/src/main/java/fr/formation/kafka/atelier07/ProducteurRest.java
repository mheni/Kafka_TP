// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier07;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Atelier 7 - Partie B.3 : produire des messages avec l'API v3 de REST Proxy.
 *
 * <p>Arguments : [nombre] [topic]. Chaque commande est envoyée par un POST HTTP, avec une
 * clé (le client) et une valeur JSON. REST Proxy répond avec la partition et l'offset.
 */
public final class ProducteurRest {

    private static final List<String> CLIENTS = List.of("alice", "bruno", "chloe", "dora", "emile");
    private static final List<String> PRODUITS = List.of("Vélo de ville", "Casque", "Antivol", "Pompe");
    private static final List<Double> PRIX = List.of(349.90, 59.00, 24.50, 15.00);

    public static void main(String[] args) throws Exception {
        int nombre = args.length > 0 ? Integer.parseInt(args[0]) : 10;
        String topic = args.length > 1 ? args[1] : Parametres.TOPIC;

        ClientRest rest = new ClientRest(Parametres.REST_URL);
        String cid = rest.identifiantCluster();
        String chemin = "/v3/clusters/" + cid + "/topics/" + topic + "/records";

        Random hasard = new Random();
        Map<Integer, Integer> parPartition = new TreeMap<>();
        for (int numero = 1; numero <= nombre; numero++) {
            String client = CLIENTS.get(hasard.nextInt(CLIENTS.size()));
            int p = hasard.nextInt(PRODUITS.size());
            Map<String, Object> commande = Map.of("id", numero, "client", client,
                    "produit", PRODUITS.get(p), "montant", PRIX.get(p));
            // Clé en JSON (le texte "alice", guillemets compris) : le consumer v2 au format
            // json décode la clé ET la valeur comme du JSON.
            Map<String, Object> enregistrement = Map.of(
                    "key", Map.of("type", "JSON", "data", client),
                    "value", Map.of("type", "JSON", "data", commande));

            JsonNode r;
            try {
                r = rest.post(chemin, enregistrement);
            } catch (ClientRest.ErreurRest e) {
                // Erreur sur toute la requête : topic introuvable, corps invalide...
                System.out.println("Requête refusée : " + e.getMessage());
                System.exit(1);
                return;
            }
            // Attention : l'API v3 peut répondre HTTP 200 même si l'enregistrement a échoué.
            // Le vrai résultat est dans error_code (200 = succès).
            if (r.path("error_code").asInt(200) != 200) {
                System.out.println("Échec de la commande " + numero + " : " + r.path("message").asText());
                continue;
            }
            int partition = r.path("partition_id").asInt();
            parPartition.merge(partition, 1, Integer::sum);
            System.out.printf("Commande %d (%-6s) -> partition %d, offset %d%n",
                    numero, client, partition, r.path("offset").asLong());
        }
        System.out.println("\nRépartition par partition : " + parPartition);
    }
}
