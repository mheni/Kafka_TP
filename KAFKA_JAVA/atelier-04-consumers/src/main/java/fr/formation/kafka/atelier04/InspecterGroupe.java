// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier04;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.admin.ListOffsetsResult.ListOffsetsResultInfo;
import org.apache.kafka.clients.admin.MemberDescription;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Atelier 4 - Partie B.4 : inspecter un groupe par le code (état, membres, offsets, lag).
 *
 * Équivalent de : kafka-consumer-groups.sh --describe --group <groupe> (--members, --state)
 *
 * Lancement :
 *   mvn -q -pl atelier-04-consumers compile exec:java \
 *       -Dexec.mainClass=fr.formation.kafka.atelier04.InspecterGroupe -Dexec.args="facturation"
 */
public class InspecterGroupe {

    public static void main(String[] args) throws Exception {
        String groupe = args.length > 0 ? args[0] : "facturation";

        Properties props = new Properties();
        props.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, Parametres.BOOTSTRAP);

        try (Admin admin = Admin.create(props)) {
            // 1. Description du groupe : état, type de protocole, membres et leurs partitions
            ConsumerGroupDescription d = admin.describeConsumerGroups(List.of(groupe))
                    .all().get().get(groupe);
            System.out.printf("Groupe %s | état : %s | protocole : %s | coordinateur : nœud %d%n",
                    groupe, d.groupState(), d.type(), d.coordinator().id());
            System.out.println("Membres : " + d.members().size());
            for (MemberDescription m : d.members()) {
                List<Integer> parts = m.assignment().topicPartitions().stream()
                        .map(TopicPartition::partition).sorted().toList();
                System.out.printf("  - %-22s hôte %-15s partitions %s%n", m.clientId(), m.host(), parts);
            }

            // 2. Offsets validés (committed) par le groupe, par partition
            Map<TopicPartition, OffsetAndMetadata> valides = admin.listConsumerGroupOffsets(groupe)
                    .partitionsToOffsetAndMetadata().get();
            if (valides.isEmpty()) {
                System.out.println("Aucun offset validé pour ce groupe.");
                return;
            }

            // 3. Offsets de fin (log-end offset) des mêmes partitions
            Map<TopicPartition, OffsetSpec> demande = new HashMap<>();
            valides.keySet().forEach(tp -> demande.put(tp, OffsetSpec.latest()));
            Map<TopicPartition, ListOffsetsResultInfo> fins = admin.listOffsets(demande).all().get();

            // 4. Lag = offset de fin - offset validé
            System.out.println();
            System.out.printf("%-20s %-9s %-15s %-15s %s%n", "TOPIC", "PARTITION", "OFFSET VALIDÉ", "OFFSET DE FIN", "LAG");
            long lagTotal = 0;
            List<TopicPartition> tries = valides.keySet().stream()
                    .sorted(Comparator.comparing(TopicPartition::topic).thenComparing(TopicPartition::partition))
                    .toList();
            for (TopicPartition tp : tries) {
                long valide = valides.get(tp).offset();
                long fin = fins.get(tp).offset();
                lagTotal += fin - valide;
                System.out.printf("%-20s %-9d %-15d %-15d %d%n", tp.topic(), tp.partition(), valide, fin, fin - valide);
            }
            System.out.println("Lag total : " + lagTotal + " message(s)");
        }
    }
}
