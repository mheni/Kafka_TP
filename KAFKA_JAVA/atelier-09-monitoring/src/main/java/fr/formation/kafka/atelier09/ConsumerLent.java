// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier09;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.Metric;
import org.apache.kafka.common.MetricName;
import org.apache.kafka.common.errors.WakeupException;
import org.apache.kafka.common.serialization.StringDeserializer;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Atelier 9 - Partie B.3 : un consumer volontairement lent, qui affiche ses propres métriques.
 *
 * <p>Arguments : [pause en ms par message, 20 par défaut] [topic]. Avec 20 ms par message,
 * il traite au plus 50 messages/s : si le topic en reçoit plus, le retard augmente.
 *
 * <p>Le client Java calcule des centaines de métriques, disponibles par {@code consumer.metrics()}
 * et par JMX. On en affiche quelques-unes toutes les 5 secondes.
 */
public final class ConsumerLent {

    /** Les métriques affichées : groupe de métriques -> noms. */
    private static final Map<String, List<String>> SUIVIES = Map.of(
            "consumer-fetch-manager-metrics", List.of("records-lag-max", "records-consumed-rate", "fetch-rate"),
            "consumer-coordinator-metrics", List.of("commit-rate"));

    public static void main(String[] args) {
        long pause = args.length > 0 ? Long.parseLong(args[0]) : 20;
        String topic = args.length > 1 ? args[1] : Parametres.TOPIC;

        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, Parametres.BOOTSTRAP);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "groupe-lent");
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        // Petits lots, pour que le consumer reste réactif malgré sa lenteur
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 50);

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

        System.out.println("Lecture de " + topic + ", " + pause + " ms par message. Ctrl+C pour arrêter.");
        long prochainAffichage = System.currentTimeMillis() + 5000;
        try {
            consumer.subscribe(List.of(topic));
            while (true) {
                for (ConsumerRecord<String, String> ignore : consumer.poll(Duration.ofSeconds(1))) {
                    Thread.sleep(pause);   // le "traitement"
                }
                if (System.currentTimeMillis() >= prochainAffichage) {
                    afficherMetriques(consumer.metrics());
                    prochainAffichage += 5000;
                }
            }
        } catch (WakeupException e) {
            // arrêt demandé par Ctrl+C
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            consumer.close();
        }
    }

    private static void afficherMetriques(Map<MetricName, ? extends Metric> metriques) {
        StringBuilder ligne = new StringBuilder("[métriques client]");
        metriques.forEach((nom, valeur) -> {
            List<String> noms = SUIVIES.get(nom.group());
            // Les métriques globales n'ont pas d'étiquette "topic" ni "partition"
            if (noms != null && noms.contains(nom.name()) && !nom.tags().containsKey("topic")) {
                Object v = valeur.metricValue();
                ligne.append(' ').append(nom.name()).append('=')
                        .append(v instanceof Double d ? String.format("%.1f", d) : v);
            }
        });
        System.out.println(ligne);
    }
}
