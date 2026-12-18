// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier06;

import io.confluent.kafka.serializers.KafkaAvroDeserializer;
import org.apache.avro.generic.GenericRecord;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;

import java.time.Duration;
import java.util.List;
import java.util.Properties;

/**
 * Atelier 6 - Partie B.4 : un consumer qui lit des commandes Avro, quelle que soit leur version.
 *
 * Pour chaque message, le désérialiseur lit l'identifiant du schéma (octets 1 à 4),
 * récupère ce schéma dans Schema Registry (une seule fois, puis il le garde en cache)
 * et décode les données.
 *
 * Lancement : mvn -q -pl atelier-06-schema-registry compile exec:java \
 *                 -Dexec.mainClass=fr.formation.kafka.atelier06.ConsumerAvro
 */
public class ConsumerAvro {

    public static void main(String[] args) {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, Parametres.BOOTSTRAP);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "consumer-avro");
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        // Le désérialiseur Avro : sans autre réglage, il renvoie des GenericRecord décodés
        // avec le schéma d'ÉCRITURE de chaque message
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, KafkaAvroDeserializer.class.getName());
        props.put("schema.registry.url", Parametres.REGISTRY_URL);

        try (KafkaConsumer<String, GenericRecord> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(Parametres.TOPIC));
            System.out.println("Lecture de " + Parametres.TOPIC + ". Ctrl+C pour arrêter.");
            while (true) {
                for (ConsumerRecord<String, GenericRecord> m : consumer.poll(Duration.ofMillis(1000))) {
                    GenericRecord c = m.value();
                    // hasField : les champs ajoutés dans une version récente n'existent pas
                    // dans les messages écrits avec une version plus ancienne
                    String devise = c.hasField("devise") ? String.valueOf(c.get("devise")) : "(pas de devise)";
                    String ville = c.hasField("ville") && c.get("ville") != null ? ", " + c.get("ville") : "";
                    System.out.printf("[%d champs] commande %s : %s, %s, %s %s%s%n",
                            c.getSchema().getFields().size(), c.get("id"), c.get("client"),
                            c.get("produit"), c.get("montant"), devise, ville);
                }
            }
        }
    }
}
