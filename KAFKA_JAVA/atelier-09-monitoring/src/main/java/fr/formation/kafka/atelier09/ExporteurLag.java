// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier09;

import com.sun.net.httpserver.HttpServer;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.GroupListing;
import org.apache.kafka.clients.admin.ListOffsetsResult.ListOffsetsResultInfo;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.GroupType;
import org.apache.kafka.common.TopicPartition;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Atelier 9 - Partie B.2 : un exporteur Prometheus du retard (lag) des consumers.
 *
 * <p>Les brokers Kafka ne publient pas le lag des groupes : il faut le calculer. À chaque
 * collecte de Prometheus (toutes les 10 s), ce programme liste les groupes, lit leurs offsets
 * validés et les offsets de fin des mêmes partitions, et publie
 * {@code lag = offset de fin - offset validé} sur http://localhost:9308/metrics.
 *
 * <p>Les noms des métriques reprennent ceux de kafka_exporter, un exporteur très répandu :
 * le tableau de bord fonctionne avec l'un ou l'autre.
 */
public final class ExporteurLag {

    public static void main(String[] args) throws Exception {
        Properties props = new Properties();
        props.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, Parametres.BOOTSTRAP);
        Admin admin = Admin.create(props);

        // Un mini-serveur HTTP, fourni avec Java : une seule route, /metrics
        HttpServer serveur = HttpServer.create(new InetSocketAddress(Parametres.PORT), 0);
        serveur.createContext("/metrics", echange -> {
            byte[] corps = metriques(admin).getBytes(StandardCharsets.UTF_8);
            // Le format texte de Prometheus, version 0.0.4
            echange.getResponseHeaders().set("Content-Type", "text/plain; version=0.0.4; charset=utf-8");
            echange.sendResponseHeaders(200, corps.length);
            try (OutputStream sortie = echange.getResponseBody()) {
                sortie.write(corps);
            }
        });
        serveur.start();
        System.out.println("Exporteur de lag : http://localhost:" + Parametres.PORT + "/metrics (Ctrl+C pour arrêter)");

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            serveur.stop(0);
            admin.close();
        }));
    }

    /** Calcule les lags et les écrit au format texte de Prometheus. */
    static String metriques(Admin admin) {
        StringBuilder lags = new StringBuilder()
                .append("# HELP kafka_consumergroup_lag Retard d'un groupe sur une partition, en messages\n")
                .append("# TYPE kafka_consumergroup_lag gauge\n");
        StringBuilder valides = new StringBuilder()
                .append("# HELP kafka_consumergroup_current_offset Offset validé par le groupe\n")
                .append("# TYPE kafka_consumergroup_current_offset gauge\n");
        StringBuilder fins = new StringBuilder()
                .append("# HELP kafka_topic_partition_current_offset Offset de fin de la partition\n")
                .append("# TYPE kafka_topic_partition_current_offset gauge\n");
        int succes = 1;
        long debut = System.nanoTime();
        try {
            Set<TopicPartition> dejaVues = new HashSet<>();
            // 1. Les groupes. On écarte les "share groups" (atelier 4), qui n'ont pas d'offsets validés.
            for (GroupListing groupe : admin.listGroups().all().get(10, TimeUnit.SECONDS)) {
                if (groupe.type().orElse(GroupType.CLASSIC) == GroupType.SHARE) {
                    continue;
                }
                String id = groupe.groupId();
                // 2. Les offsets validés du groupe
                Map<TopicPartition, OffsetAndMetadata> offsetsValides;
                try {
                    // Copie modifiable : on retire ensuite les partitions sans offset validé
                    offsetsValides = new HashMap<>(admin.listConsumerGroupOffsets(id)
                            .partitionsToOffsetAndMetadata().get(10, TimeUnit.SECONDS));
                } catch (Exception e) {   // groupe supprimé entre-temps...
                    System.out.println("Groupe " + id + " ignoré : " + e.getMessage());
                    continue;
                }
                offsetsValides.values().removeIf(o -> o == null);
                if (offsetsValides.isEmpty()) {
                    continue;
                }
                // 3. Les offsets de fin des mêmes partitions
                Map<TopicPartition, OffsetSpec> demande = new HashMap<>();
                offsetsValides.keySet().forEach(tp -> demande.put(tp, OffsetSpec.latest()));
                Map<TopicPartition, ListOffsetsResultInfo> offsetsFin =
                        admin.listOffsets(demande).all().get(10, TimeUnit.SECONDS);

                // 4. lag = fin - validé
                offsetsValides.entrySet().stream()
                        .sorted(Comparator.comparing((Map.Entry<TopicPartition, OffsetAndMetadata> e) -> e.getKey().toString()))
                        .forEach(e -> {
                            TopicPartition tp = e.getKey();
                            long valide = e.getValue().offset();
                            long fin = offsetsFin.get(tp).offset();
                            String etiquettes = "consumergroup=\"" + id + "\",topic=\"" + tp.topic()
                                    + "\",partition=\"" + tp.partition() + "\"";
                            lags.append("kafka_consumergroup_lag{").append(etiquettes).append("} ")
                                    .append(Math.max(fin - valide, 0)).append('\n');
                            valides.append("kafka_consumergroup_current_offset{").append(etiquettes).append("} ")
                                    .append(valide).append('\n');
                            if (dejaVues.add(tp)) {
                                fins.append("kafka_topic_partition_current_offset{topic=\"").append(tp.topic())
                                        .append("\",partition=\"").append(tp.partition()).append("\"} ")
                                        .append(fin).append('\n');
                            }
                        });
            }
        } catch (Exception e) {   // cluster injoignable...
            System.out.println("Calcul des lags impossible : " + e);
            succes = 0;
        }
        double duree = (System.nanoTime() - debut) / 1e9;
        return lags.toString() + valides + fins
                + "# HELP kafka_lag_exporter_succes 1 si le dernier calcul a réussi, 0 sinon\n"
                + "# TYPE kafka_lag_exporter_succes gauge\n"
                + "kafka_lag_exporter_succes " + succes + "\n"
                + "# HELP kafka_lag_exporter_collecte_secondes Durée du calcul des lags\n"
                + "# TYPE kafka_lag_exporter_collecte_secondes gauge\n"
                + "kafka_lag_exporter_collecte_secondes " + duree + "\n";
    }
}
