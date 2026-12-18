// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier01;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;

import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

/**
 * Atelier 1 - Partie B.2 : envoyer un message puis le relire.
 *
 * Équivalent des commandes kafka-console-producer.sh et kafka-console-consumer.sh,
 * mais on voit en plus OÙ le message a été écrit (partition, offset).
 *
 * Lancement :
 *   mvn -q -pl atelier-01-installation compile exec:java \
 *       -Dexec.mainClass=fr.formation.kafka.atelier01.PremierMessage
 */
public class PremierMessage {

    private static final String TOPIC = "atelier1-test";

    public static void main(String[] args) throws Exception {
        String bootstrap = System.getenv().getOrDefault(
                "KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292");

        String texte = "Bonjour depuis Java à " + LocalTime.now().withNano(0);

        // ----------------------------------------------------------------- PRODUCER
        Properties prodConfig = new Properties();
        prodConfig.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap);
        // Kafka ne transporte que des octets : le "serializer" transforme la clé et
        // la valeur (ici des chaînes de caractères) en octets.
        prodConfig.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        prodConfig.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());

        try (KafkaProducer<String, String> producer = new KafkaProducer<>(prodConfig)) {
            ProducerRecord<String, String> message = new ProducerRecord<>(TOPIC, texte);

            // send() est asynchrone ; .get() attend ici l'accusé de réception du broker
            // pour pouvoir afficher le résultat (pratique pour apprendre, à éviter en
            // production où l'on préfère un callback : voir atelier 3).
            RecordMetadata meta = producer.send(message).get();
            System.out.printf("Message envoyé : \"%s\"%n", texte);
            System.out.printf("  -> topic %s, partition %d, offset %d%n",
                    meta.topic(), meta.partition(), meta.offset());
        }

        // ----------------------------------------------------------------- CONSUMER
        Properties consConfig = new Properties();
        consConfig.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap);
        // Un nouveau groupe à chaque lancement : il n'a aucun offset enregistré...
        consConfig.put(ConsumerConfig.GROUP_ID_CONFIG, "atelier1-" + UUID.randomUUID());
        // ... donc "earliest" le fait partir du début du topic (comme --from-beginning)
        consConfig.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        consConfig.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        consConfig.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(consConfig)) {
            consumer.subscribe(List.of(TOPIC));
            System.out.println("Lecture du topic " + TOPIC + " (10 secondes maximum)...");

            boolean trouve = false;
            long fin = System.currentTimeMillis() + 10_000;
            // poll() demande au cluster les nouveaux messages, en attendant au plus 500 ms
            while (!trouve && System.currentTimeMillis() < fin) {
                ConsumerRecords<String, String> messages = consumer.poll(Duration.ofMillis(500));
                for (ConsumerRecord<String, String> m : messages) {
                    System.out.printf("  lu : partition %d, offset %d -> %s%n",
                            m.partition(), m.offset(), m.value());
                    if (texte.equals(m.value())) {
                        trouve = true;
                    }
                }
            }
            System.out.println(trouve
                    ? "Succès : le message envoyé a bien été relu."
                    : "Message non retrouvé : vérifiez que le cluster tourne et que le topic existe.");
        }
    }
}
