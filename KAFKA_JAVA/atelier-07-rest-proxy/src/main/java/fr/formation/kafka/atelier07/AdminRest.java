// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier07;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/**
 * Atelier 7 - Partie B.2 : administrer le cluster avec l'API v3 de REST Proxy.
 *
 * <pre>
 *   (sans argument)                cluster, brokers, topics, groupes et lag
 *   creer &lt;topic&gt; &lt;partitions&gt;     crée un topic (RF = 3)
 *   supprimer &lt;topic&gt;              supprime un topic
 * </pre>
 */
public final class AdminRest {

    public static void main(String[] args) throws Exception {
        ClientRest rest = new ClientRest(Parametres.REST_URL);
        try {
            String cid = rest.identifiantCluster();
            if (args.length >= 3 && args[0].equals("creer")) {
                Map<String, Object> corps = Map.of(
                        "topic_name", args[1],
                        "partitions_count", Integer.parseInt(args[2]),
                        "replication_factor", 3,
                        "configs", List.of(Map.of("name", "min.insync.replicas", "value", "2")));
                JsonNode r = rest.post("/v3/clusters/" + cid + "/topics", corps);
                System.out.println("Topic " + r.path("topic_name").asText() + " créé : "
                        + r.path("partitions_count").asInt() + " partitions");
            } else if (args.length >= 2 && args[0].equals("supprimer")) {
                rest.delete("/v3/clusters/" + cid + "/topics/" + args[1]);
                System.out.println("Topic " + args[1] + " supprimé");
            } else {
                afficher(rest, cid);
            }
        } catch (ClientRest.ErreurRest e) {
            System.out.println("Refusé par REST Proxy : " + e.getMessage());
            System.exit(1);
        }
    }

    private static void afficher(ClientRest rest, String cid) throws Exception {
        System.out.println("Cluster : " + cid);

        // GET /v3/clusters/{id}/brokers
        for (JsonNode b : rest.get("/v3/clusters/" + cid + "/brokers").path("data")) {
            System.out.printf("  broker %d : %s:%d%n",
                    b.path("broker_id").asInt(), b.path("host").asText(), b.path("port").asInt());
        }

        // GET /v3/clusters/{id}/topics (on masque les topics internes : __consumer_offsets...)
        System.out.println("\nTopics :");
        for (JsonNode t : rest.get("/v3/clusters/" + cid + "/topics").path("data")) {
            if (!t.path("is_internal").asBoolean()) {
                System.out.printf("  %-40s %d partition(s), RF %d%n", t.path("topic_name").asText(),
                        t.path("partitions_count").asInt(), t.path("replication_factor").asInt());
            }
        }

        // GET /v3/clusters/{id}/consumer-groups, puis le résumé du lag de chaque groupe
        System.out.println("\nGroupes de consumers :");
        for (JsonNode g : rest.get("/v3/clusters/" + cid + "/consumer-groups").path("data")) {
            String gid = g.path("consumer_group_id").asText();
            String detail;
            try {
                JsonNode lag = rest.get("/v3/clusters/" + cid + "/consumer-groups/" + gid + "/lag-summary");
                detail = "lag total " + lag.path("total_lag").asLong() + ", lag max " + lag.path("max_lag").asLong();
            } catch (ClientRest.ErreurRest e) {
                detail = "pas d'offsets validés";
            }
            System.out.printf("  %-30s état %-12s %s%n", gid, g.path("state").asText(), detail);
        }
    }
}
