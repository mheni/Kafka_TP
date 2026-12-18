// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.projet;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.kafka.clients.consumer.ConsumerRebalanceListener;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.WakeupException;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Projet Vélib - Jalons 2 et 3 : le moniteur des stations.
 *
 * <p>Version améliorée du TP « Créer votre première application Kafka » : affiche les variations
 * de vélos de chaque station, publie un événement dans velib-stations-vides quand une station
 * devient vide (puis de nouveau disponible), envoie les messages invalides dans velib-erreurs,
 * et valide les offsets après traitement. Lancez-en plusieurs : les partitions sont réparties.
 */
public final class Moniteur {

    /** Résultat de l'analyse d'une station : variation de vélos (0 si aucune) et événement (ou null). */
    record Analyse(int variation, String evenement) { }

    static Analyse analyser(Map<String, JsonNode> etat, String cle, JsonNode station) {
        JsonNode avant = etat.put(cle, station);
        if (avant == null) {   // première fois qu'on voit cette station
            return new Analyse(0, Commun.estVide(station) ? "vide" : null);
        }
        int variation = station.path("available_bikes").asInt() - avant.path("available_bikes").asInt();
        String evenement = null;
        if (Commun.estVide(station) && !Commun.estVide(avant)) {
            evenement = "vide";
        } else if (Commun.estVide(avant) && !Commun.estVide(station)) {
            evenement = "disponible";
        }
        return new Analyse(variation, evenement);
    }

    public static void main(String[] args) {
        Properties pc = Commun.configuration();
        pc.put("group.id", "velib-monitor-stations");
        pc.put("auto.offset.reset", "latest");
        pc.put("enable.auto.commit", "false");
        pc.put("key.deserializer", StringDeserializer.class.getName());
        pc.put("value.deserializer", StringDeserializer.class.getName());
        Properties pp = Commun.configuration();
        pp.put("key.serializer", StringSerializer.class.getName());
        pp.put("value.serializer", StringSerializer.class.getName());
        pp.put("acks", "all");

        KafkaConsumer<String, String> consumer = new KafkaConsumer<>(pc);
        KafkaProducer<String, String> producer = new KafkaProducer<>(pp);
        Thread principal = Thread.currentThread();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            consumer.wakeup();
            try {
                principal.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));

        Map<String, JsonNode> etat = new HashMap<>();   // dernier état connu, pour NOS partitions
        System.out.println("Surveillance de " + Commun.STATIONS + ". Ctrl+C pour arrêter.");
        try {
            consumer.subscribe(List.of(Commun.STATIONS), new ConsumerRebalanceListener() {
                @Override
                public void onPartitionsRevoked(Collection<TopicPartition> partitions) { }

                @Override
                public void onPartitionsAssigned(Collection<TopicPartition> partitions) {
                    System.out.println("[rééquilibrage] partitions reçues : "
                            + partitions.stream().map(TopicPartition::partition).sorted().toList());
                }
            });
            while (true) {
                ConsumerRecords<String, String> messages = consumer.poll(Duration.ofSeconds(1));
                for (ConsumerRecord<String, String> m : messages) {
                    ObjectNode station;
                    try {
                        station = Commun.lireStation(m.value());
                    } catch (IllegalArgumentException e) {
                        ProducerRecord<String, String> erreur = new ProducerRecord<>(Commun.ERREURS, m.key(), m.value());
                        erreur.headers().add(new RecordHeader("erreur", e.getMessage().getBytes(StandardCharsets.UTF_8)));
                        erreur.headers().add(new RecordHeader("origine",
                                (m.topic() + "/" + m.partition() + "/" + m.offset()).getBytes(StandardCharsets.UTF_8)));
                        producer.send(erreur);
                        continue;
                    }
                    Analyse a = analyser(etat, m.key(), station);
                    if (a.variation() != 0) {
                        System.out.printf("%+d %s (%s)%n", a.variation(), station.path("address").asText("?"),
                                station.path("contract_name").asText());
                    }
                    if (a.evenement() != null) {
                        ObjectNode evt = Commun.JSON.createObjectNode()
                                .put("station", m.key()).put("evenement", a.evenement())
                                .put("nom", station.path("name").asText()).put("adresse", station.path("address").asText())
                                .put("ville", station.path("contract_name").asText())
                                .put("places", station.path("bike_stands").asInt())
                                .put("horodatage", System.currentTimeMillis());
                        producer.send(new ProducerRecord<>(Commun.STATIONS_VIDES, m.key(), evt.toString()));
                    }
                }
                if (!messages.isEmpty()) {
                    producer.flush();
                    consumer.commitSync();
                }
            }
        } catch (WakeupException e) {
            // arrêt demandé par Ctrl+C
        } finally {
            consumer.close();
            producer.close();
        }
    }
}
