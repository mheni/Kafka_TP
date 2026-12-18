// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier03;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;

import java.util.Properties;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Atelier 3 - Partie B.2 : voir l'accusé de réception (ack) de chaque message.
 *
 * Arguments : niveau d'acks (0, 1 ou all), topic, nombre de messages.
 * Lancement :
 *   mvn -q -pl atelier-03-producers compile exec:java -Dexec.args="all paiements 10"
 */
public class ProducteurAcks {

    public static void main(String[] args) throws Exception {
        String acks = args.length > 0 ? args[0] : "all";
        String topic = args.length > 1 ? args[1] : "paiements";
        int nombre = args.length > 2 ? Integer.parseInt(args[2]) : 10;

        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, Parametres.BOOTSTRAP);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        // Le niveau d'accusé de réception demandé au broker
        props.put(ProducerConfig.ACKS_CONFIG, acks);
        // L'idempotence exige acks=all : on l'active seulement dans ce cas
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, String.valueOf("all".equals(acks)));

        System.out.printf("Envoi de %d messages dans %s avec acks=%s%n%n", nombre, topic, acks);
        AtomicLong cumulMicros = new AtomicLong();   // somme des temps de réponse

        try (KafkaProducer<String, String> producer = new KafkaProducer<>(props)) {
            for (int i = 1; i <= nombre; i++) {
                String cle = "compte-" + (i % 3);
                String valeur = "paiement n°" + i;
                long depart = System.nanoTime();     // heure d'envoi, pour mesurer la latence

                // Le callback est appelé quand le producer reçoit l'ack (ou une erreur)
                producer.send(new ProducerRecord<>(topic, cle, valeur), (meta, erreur) -> {
                    long micros = (System.nanoTime() - depart) / 1_000;
                    cumulMicros.addAndGet(micros);
                    if (erreur != null) {
                        System.out.printf("  %-14s ÉCHEC : %s%n", valeur, erreur);
                    } else {
                        // Avec acks=0, le broker ne répond pas : l'offset est inconnu (-1)
                        System.out.printf("  %-14s partition %d, offset %-5d (%.2f ms)%n",
                                valeur, meta.partition(), meta.offset(), micros / 1000.0);
                    }
                });
                Thread.sleep(100);                   // un message toutes les 100 ms : plus lisible
            }
            producer.flush();
        }
        System.out.printf("%nTemps de réponse moyen : %.2f ms%n", cumulMicros.get() / 1000.0 / nombre);
    }
}
