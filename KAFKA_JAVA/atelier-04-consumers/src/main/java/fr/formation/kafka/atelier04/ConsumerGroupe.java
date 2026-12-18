// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier04;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRebalanceListener;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.WakeupException;
import org.apache.kafka.common.serialization.StringDeserializer;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Properties;

/**
 * Atelier 4 - Partie B.2 : un consumer membre d'un groupe, qui affiche les partitions
 * qu'on lui attribue ou retire à chaque rééquilibrage.
 *
 * Arguments : nom du groupe (facturation), protocole (classic ou consumer).
 * Lancez-le dans plusieurs terminaux pour voir les partitions se répartir :
 *   mvn -q -pl atelier-04-consumers compile exec:java -Dexec.args="facturation classic"
 */
public class ConsumerGroupe {

    public static void main(String[] args) {
        String groupe = args.length > 0 ? args[0] : "facturation";
        String protocole = args.length > 1 ? args[1] : "classic";
        // Un nom lisible pour ce consumer : "consumer-" suivi du numéro de processus
        String nom = "consumer-" + ProcessHandle.current().pid();

        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, Parametres.BOOTSTRAP);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        // Le groupe : tous les consumers qui ont le même group.id se partagent les partitions
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupe);
        props.put(ConsumerConfig.CLIENT_ID_CONFIG, nom);
        // Point de départ quand le groupe n'a encore aucun offset enregistré
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        // "classic" : protocole historique ; "consumer" : nouveau protocole (KIP-848, Kafka 4.0)
        props.put(ConsumerConfig.GROUP_PROTOCOL_CONFIG, protocole);
        // Le commit des offsets est automatique (enable.auto.commit=true par défaut),
        // toutes les 5 secondes (auto.commit.interval.ms).

        KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props);

        // Arrêt propre sur Ctrl+C : wakeup() fait sortir poll() avec une WakeupException
        Thread principal = Thread.currentThread();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            consumer.wakeup();
            try {
                principal.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));

        // Le "rebalance listener" est prévenu à chaque changement de répartition
        ConsumerRebalanceListener ecouteur = new ConsumerRebalanceListener() {
            @Override
            public void onPartitionsAssigned(Collection<TopicPartition> partitions) {
                System.out.println(">>> " + nom + " reçoit les partitions : " + numeros(partitions));
            }

            @Override
            public void onPartitionsRevoked(Collection<TopicPartition> partitions) {
                if (!partitions.isEmpty()) {
                    System.out.println("<<< " + nom + " rend les partitions : " + numeros(partitions));
                }
            }
        };

        try {
            consumer.subscribe(List.of(Parametres.TOPIC), ecouteur);
            System.out.printf("%s a rejoint le groupe \"%s\" (protocole %s). Ctrl+C pour quitter.%n",
                    nom, groupe, protocole);
            while (true) {
                for (ConsumerRecord<String, String> m : consumer.poll(Duration.ofMillis(500))) {
                    System.out.printf("  partition %d | offset %-5d | %-9s | %s%n",
                            m.partition(), m.offset(), m.key(), m.value());
                }
            }
        } catch (WakeupException e) {
            // Arrêt demandé : rien à faire, on passe au close()
        } finally {
            // close() valide les derniers offsets et prévient le groupe : rééquilibrage immédiat
            consumer.close();
            System.out.println(nom + " a quitté le groupe.");
        }
    }

    /** Affiche les numéros de partitions, triés : [0, 2]. */
    private static List<Integer> numeros(Collection<TopicPartition> partitions) {
        return partitions.stream().map(TopicPartition::partition).sorted().toList();
    }
}
