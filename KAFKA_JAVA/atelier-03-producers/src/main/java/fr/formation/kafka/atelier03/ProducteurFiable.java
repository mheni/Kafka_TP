// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier03;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.errors.RetriableException;
import org.apache.kafka.common.serialization.StringSerializer;

import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Atelier 3 - Partie B.3 : un producer configuré pour ne pas perdre de messages,
 * qui envoie un paiement toutes les 500 ms jusqu'à Ctrl+C.
 *
 * Lancement (topic paiements-strict par défaut) :
 *   mvn -q -pl atelier-03-producers compile exec:java \
 *       -Dexec.mainClass=fr.formation.kafka.atelier03.ProducteurFiable
 */
public class ProducteurFiable {

    private static volatile boolean continuer = true;

    public static void main(String[] args) throws Exception {
        String topic = args.length > 0 ? args[0] : "paiements-strict";

        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, Parametres.BOOTSTRAP);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());

        // ---- Durabilité : l'écriture n'est confirmée que si toutes les copies à jour l'ont
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        // ---- Pas de doublon en cas de nouvel essai (valeur par défaut depuis Kafka 3.0)
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, "true");
        // ---- Délais : chaque requête attend 5 s ; un message est abandonné après 15 s
        //      au total, nouveaux essais compris (120 s par défaut, raccourci pour le TP)
        props.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, "5000");
        props.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, "15000");
        // ---- Débit : regrouper les messages pendant 10 ms et compresser les lots
        props.put(ProducerConfig.LINGER_MS_CONFIG, "10");
        props.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, "lz4");

        AtomicInteger reussis = new AtomicInteger();
        AtomicInteger echoues = new AtomicInteger();

        KafkaProducer<String, String> producer = new KafkaProducer<>(props);

        // À l'arrêt (Ctrl+C) : sortir de la boucle, envoyer ce qui reste, fermer proprement
        Thread principal = Thread.currentThread();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            continuer = false;
            try {
                principal.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));

        System.out.println("Envoi d'un paiement toutes les 500 ms dans " + topic + " (Ctrl+C pour arrêter)");
        int numero = 0;
        try {
            while (continuer) {
                numero++;
                String cle = "compte-" + (numero % 5);
                String valeur = "paiement n°" + numero + " de 10 €";
                final int n = numero;
                producer.send(new ProducerRecord<>(topic, cle, valeur), (meta, erreur) -> {
                    if (erreur == null) {
                        reussis.incrementAndGet();
                        System.out.printf("OK     n°%-4d -> partition %d, offset %d%n", n, meta.partition(), meta.offset());
                    } else {
                        echoues.incrementAndGet();
                        // RetriableException : une erreur passagère que le producer a déjà
                        // réessayée jusqu'à delivery.timeout.ms ; les autres sont définitives
                        String nature = erreur instanceof RetriableException ? "passagère" : "définitive";
                        System.out.printf("ÉCHEC  n°%-4d -> %s (erreur %s)%n",
                                n, erreur.getClass().getSimpleName(), nature);
                    }
                });
                Thread.sleep(500);
            }
        } finally {
            producer.close();   // close() attend l'envoi des messages en cours (flush)
            System.out.printf("%nBilan : %d réussis, %d échoués%n", reussis.get(), echoues.get());
        }
    }
}
