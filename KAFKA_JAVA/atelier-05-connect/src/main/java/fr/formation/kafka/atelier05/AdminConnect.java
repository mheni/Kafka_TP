// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier05;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Iterator;
import java.util.Map;

/**
 * Atelier 5 - Partie B.4 : piloter Kafka Connect par son API REST, depuis Java.
 *
 *   sans argument   : affiche les connecteurs et l'état de leurs tâches
 *   "redemarrer"    : redémarre les connecteurs et tâches en échec (FAILED)
 *
 * Aucune bibliothèque Kafka ici : l'API REST de Kafka Connect se pilote en HTTP.
 *
 * Lancement : mvn -q -pl atelier-05-connect compile exec:java \
 *                 -Dexec.mainClass=fr.formation.kafka.atelier05.AdminConnect [-Dexec.args="redemarrer"]
 */
public class AdminConnect {

    private static final String CONNECT_URL = System.getenv().getOrDefault("CONNECT_URL", "http://localhost:8083");
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ObjectMapper JSON = new ObjectMapper();

    public static void main(String[] args) throws Exception {
        boolean redemarrer = args.length > 0 && args[0].equals("redemarrer");

        // GET /connectors?expand=status : tous les connecteurs, avec leur état
        JsonNode connecteurs = appeler("GET", "/connectors?expand=status");
        if (connecteurs == null || connecteurs.isEmpty()) {
            System.out.println("Aucun connecteur.");
            return;
        }

        Iterator<Map.Entry<String, JsonNode>> it = connecteurs.fields();
        while (it.hasNext()) {
            Map.Entry<String, JsonNode> e = it.next();
            String nom = e.getKey();
            JsonNode statut = e.getValue().get("status");
            String etat = statut.get("connector").get("state").asText();
            System.out.printf("%-20s type %-7s connecteur : %s%n", nom, statut.get("type").asText(), etat);

            boolean enEchec = etat.equals("FAILED");
            for (JsonNode tache : statut.get("tasks")) {
                System.out.printf("    tâche %d sur %s : %s%n", tache.get("id").asInt(),
                        tache.get("worker_id").asText(), tache.get("state").asText());
                if (tache.get("state").asText().equals("FAILED")) {
                    enEchec = true;
                    // La première ligne de la trace Java suffit souvent à comprendre l'erreur
                    System.out.println("      erreur : " + tache.path("trace").asText().lines().findFirst().orElse(""));
                }
            }
            if (enEchec && redemarrer) {
                // POST .../restart?includeTasks=true&onlyFailed=true : ne relance que ce qui a échoué
                appeler("POST", "/connectors/" + nom + "/restart?includeTasks=true&onlyFailed=true");
                System.out.println("    -> redémarrage demandé pour " + nom);
            }
        }
    }

    /** Envoie une requête HTTP à l'API REST et renvoie la réponse JSON (ou null). */
    private static JsonNode appeler(String methode, String chemin) throws Exception {
        HttpRequest requete = HttpRequest.newBuilder(URI.create(CONNECT_URL + chemin))
                .method(methode, HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> reponse = HTTP.send(requete, HttpResponse.BodyHandlers.ofString());
        if (reponse.statusCode() >= 400) {
            throw new IllegalStateException("Erreur HTTP " + reponse.statusCode() + " : " + reponse.body());
        }
        return reponse.body().isBlank() ? null : JSON.readTree(reponse.body());
    }
}
