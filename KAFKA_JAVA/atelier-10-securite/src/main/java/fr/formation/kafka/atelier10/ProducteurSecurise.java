// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier10;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.serialization.StringSerializer;

import java.util.Properties;
import java.util.concurrent.ExecutionException;

/**
 * Atelier 10 - Partie B.2 : un producer qui se connecte au cluster sécurisé.
 *
 * <pre>KAFKA_USER=alice KAFKA_PASSWORD=alice-secret mvn ... -Dexec.args="[nombre] [topic]"</pre>
 */
public final class ProducteurSecurise {

    public static void main(String[] args) {
        int nombre = args.length > 0 ? Integer.parseInt(args[0]) : 5;
        String topic = args.length > 1 ? args[1] : Parametres.TOPIC;

        Properties props = Parametres.securite();
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        // Échouer vite en cas de refus, plutôt qu'attendre 60 s (défaut de max.block.ms)
        props.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 10000);

        System.out.println("Connexion en tant que " + Parametres.utilisateur() + ", envoi dans " + topic);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(props)) {
            for (int i = 1; i <= nombre; i++) {
                String valeur = "{\"id\":" + i + ",\"client\":\"" + Parametres.utilisateur() + "\",\"montant\":" + (10 * i) + "}";
                // get() attend la réponse : on voit tout de suite un éventuel refus
                RecordMetadata md = producer.send(new ProducerRecord<>(topic, "commande-" + i, valeur)).get();
                System.out.printf("Envoyé : commande-%d -> partition %d, offset %d%n", i, md.partition(), md.offset());
            }
        } catch (ExecutionException e) {
            System.out.println("Refusé : " + Parametres.expliquer(e.getCause()));
        } catch (KafkaException e) {
            System.out.println("Refusé : " + Parametres.expliquer(e.getCause() != null ? e.getCause() : e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
