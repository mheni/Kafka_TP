// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier02;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;

import java.time.Duration;
import java.util.List;
import java.util.Properties;

/**
 * Atelier 2 - Partie B.4 : lire une partition précise, du début à la fin.
 *
 * Équivalent de : kafka-console-consumer.sh --partition N --offset earliest
 *
 * Lancement (topic commandes, partition 0 par défaut) :
 *   mvn -q -pl atelier-02-topics compile exec:java \
 *       -Dexec.mainClass=fr.formation.kafka.atelier02.LecturePartition -Dexec.args="commandes 2"
 */
public class LecturePartition {

    public static void main(String[] args) {
        String topic = args.length > 0 ? args[0] : "commandes";
        int numero = args.length > 1 ? Integer.parseInt(args[1]) : 0;

        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, Parametres.BOOTSTRAP);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        // Pas de groupe ici : on choisit soi-même la partition (assign) et on n'enregistre
        // aucune position. Les groupes sont le sujet de l'atelier 4.
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            TopicPartition partition = new TopicPartition(topic, numero);

            // assign : "je lis CETTE partition", sans passer par un groupe
            consumer.assign(List.of(partition));
            // seekToBeginning : se placer sur le premier message encore présent
            consumer.seekToBeginning(List.of(partition));

            // Offset de fin = prochain offset qui sera écrit : on s'arrête quand on l'atteint
            long fin = consumer.endOffsets(List.of(partition)).get(partition);
            System.out.printf("Lecture de %s, partition %d (offset de fin : %d)%n", topic, numero, fin);

            long position = consumer.position(partition);
            while (position < fin) {
                for (ConsumerRecord<String, String> m : consumer.poll(Duration.ofMillis(500))) {
                    System.out.printf("  offset %-4d clé=%-10s valeur=%s%n", m.offset(), m.key(), m.value());
                }
                position = consumer.position(partition);
            }
            System.out.println("Fin de la partition atteinte.");
        }
    }
}
