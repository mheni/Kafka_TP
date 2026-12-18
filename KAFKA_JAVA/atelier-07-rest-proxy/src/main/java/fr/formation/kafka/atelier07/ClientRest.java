// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier07;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Un petit client HTTP pour REST Proxy, basé sur le HttpClient du JDK et sur Jackson.
 * Aucune bibliothèque Kafka : c'est tout l'intérêt de REST Proxy.
 */
public final class ClientRest {

    /** Type de contenu de l'API v3 (et des requêtes d'administration). */
    public static final String JSON = "application/json";
    /** Type de contenu des requêtes de l'API v2 (consumers). */
    public static final String V2 = "application/vnd.kafka.v2+json";
    /** Messages au format JSON, en lecture avec l'API v2. */
    public static final String V2_JSON = "application/vnd.kafka.json.v2+json";

    /** Réponse HTTP en erreur (4xx ou 5xx) renvoyée par REST Proxy. */
    public static final class ErreurRest extends IOException {
        public final int statut;
        public final int code;

        ErreurRest(int statut, int code, String message) {
            super("HTTP " + statut + " (code " + code + ") : " + message);
            this.statut = statut;
            this.code = code;
        }
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json = new ObjectMapper();
    private final String base;

    public ClientRest(String base) {
        this.base = base;
    }

    /**
     * Envoie une requête et renvoie la réponse JSON (ou null si la réponse est vide).
     *
     * @param corps       objet Java converti en JSON par Jackson (Map, List...), ou null
     * @param typeContenu en-tête Content-Type (JSON ou V2), ou null
     * @param accept      en-tête Accept, ou null
     */
    public JsonNode appeler(String methode, String chemin, Object corps, String typeContenu, String accept)
            throws IOException, InterruptedException {
        HttpRequest.Builder requete = HttpRequest.newBuilder(URI.create(base + chemin))
                .timeout(Duration.ofSeconds(30));
        if (typeContenu != null) {
            requete.header("Content-Type", typeContenu);
        }
        if (accept != null) {
            requete.header("Accept", accept);
        }
        requete.method(methode, corps == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(corps)));

        HttpResponse<String> reponse;
        try {
            reponse = http.send(requete.build(), HttpResponse.BodyHandlers.ofString());
        } catch (ConnectException e) {
            throw new IOException("REST Proxy injoignable sur " + base + " : est-il démarré ?", e);
        }
        String texte = reponse.body();
        JsonNode resultat = texte == null || texte.isBlank() ? null : json.readTree(texte);
        if (reponse.statusCode() >= 400) {
            int code = resultat == null ? 0 : resultat.path("error_code").asInt();
            String message = resultat == null ? "" : resultat.path("message").asText();
            throw new ErreurRest(reponse.statusCode(), code, message);
        }
        return resultat;
    }

    public JsonNode get(String chemin) throws IOException, InterruptedException {
        return appeler("GET", chemin, null, null, null);
    }

    public JsonNode post(String chemin, Object corps) throws IOException, InterruptedException {
        return appeler("POST", chemin, corps, JSON, null);
    }

    public JsonNode delete(String chemin) throws IOException, InterruptedException {
        return appeler("DELETE", chemin, null, null, null);
    }

    /** GET /v3/clusters : l'API v3 désigne toujours le cluster par son identifiant. */
    public String identifiantCluster() throws IOException, InterruptedException {
        return get("/v3/clusters").path("data").get(0).path("cluster_id").asText();
    }
}
