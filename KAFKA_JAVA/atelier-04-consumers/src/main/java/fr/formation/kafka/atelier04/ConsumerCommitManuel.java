// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier04;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRebalanceListener;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;

import java.time.Duration;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Atelier 4 - Partie B.3 : valider (commit) les offsets soi-même, après le traitement.
 *
 * Arguments : nombre de messages après lequel simuler un plantage (0 = jamais).
 * Lancement :
 *   mvn -q -pl atelier-04-consumers compile exec:java \
 *       -Dexec.mainClass=fr.formation.kafka.atelier04.ConsumerCommitManuel -Dexec.args="7"
 */
public class ConsumerCommitManuel {

    private static final String GROUPE = "comptabilite";

    public static void main(String[] args) {
        int crashApres = args.length > 0 ? Integer.parseInt(args[0]) : 0;

        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, Parametres.BOOTSTRAP);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, GROUPE);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        // On désactive le commit automatique : c'est le programme qui décide quand valider
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        // Au plus 5 messages par poll() : des petits lots, plus faciles à suivre
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, "5");

        int traites = 0;
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(Parametres.TOPIC), new ConsumerRebalanceListener() {
                @Override
                public void onPartitionsAssigned(Collection<TopicPartition> partitions) {
                    // Les offsets validés par le groupe : c'est là que la lecture va reprendre
                    Map<TopicPartition, OffsetAndMetadata> valides = consumer.committed(new HashSet<>(partitions));
                    for (TopicPartition p : partitions) {
                        OffsetAndMetadata o = valides.get(p);
                        System.out.printf("Partition %d : offset validé = %s%n",
                                p.partition(), o == null ? "aucun (début du topic)" : o.offset());
                    }
                }

                @Override
                public void onPartitionsRevoked(Collection<TopicPartition> partitions) {
                    // Rien ici : on valide après chaque lot traité
                }
            });

            System.out.println("Groupe \"" + GROUPE + "\" : commit manuel après chaque lot."
                    + (crashApres > 0 ? " Plantage simulé après " + crashApres + " messages." : ""));

            while (true) {
                ConsumerRecords<String, String> lot = consumer.poll(Duration.ofMillis(1000));
                for (ConsumerRecord<String, String> m : lot) {
                    traiter(m);
                    traites++;
                    if (crashApres > 0 && traites == crashApres) {
                        // halt() arrête la JVM brutalement, comme une panne : pas de commit, pas de close()
                        System.out.println("!!! PLANTAGE SIMULÉ après " + traites + " messages, avant le commit");
                        Runtime.getRuntime().halt(1);
                    }
                }
                if (!lot.isEmpty()) {
                    // commitSync() : valide l'offset SUIVANT le dernier message rendu par poll(),
                    // pour chaque partition, et attend la confirmation du broker
                    consumer.commitSync();
                    System.out.println("    commit effectué (" + lot.count() + " messages validés)");
                }
            }
        }
    }

    /** Le "traitement métier" : ici, un simple affichage. */
    private static void traiter(ConsumerRecord<String, String> m) {
        System.out.printf("  traité : partition %d | offset %-5d | %s%n", m.partition(), m.offset(), m.value());
    }
}
