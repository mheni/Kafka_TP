// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier10;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.errors.WakeupException;
import org.apache.kafka.common.serialization.StringDeserializer;

import java.time.Duration;
import java.util.List;
import java.util.Properties;

/**
 * Atelier 10 - Partie B.3 : un consumer qui se connecte au cluster sécurisé.
 *
 * <pre>KAFKA_USER=bruno KAFKA_PASSWORD=bruno-secret mvn ... -Dexec.args="[groupe]"</pre>
 *
 * <p>Pour lire dans un groupe, il faut DEUX autorisations : lire le topic (Read sur le topic)
 * et utiliser le groupe (Read sur le groupe).
 */
public final class ConsumerSecurise {

    public static void main(String[] args) {
        String groupe = args.length > 0 ? args[0] : Parametres.GROUPE;

        Properties props = Parametres.securite();
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupe);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());

        KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props);
        Thread principal = Thread.currentThread();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            consumer.wakeup();
            try {
                principal.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));

        System.out.println("Connexion en tant que " + Parametres.utilisateur() + ", groupe " + groupe
                + ", topic " + Parametres.TOPIC + ". Ctrl+C pour arrêter.");
        try {
            consumer.subscribe(List.of(Parametres.TOPIC));
            while (true) {
                for (ConsumerRecord<String, String> m : consumer.poll(Duration.ofSeconds(1))) {
                    System.out.printf("partition %d offset %d | %s = %s%n", m.partition(), m.offset(), m.key(), m.value());
                }
            }
        } catch (WakeupException e) {
            // arrêt demandé par Ctrl+C
        } catch (KafkaException e) {
            System.out.println("Refusé : " + Parametres.expliquer(e));
        } finally {
            consumer.close();
        }
    }
}
