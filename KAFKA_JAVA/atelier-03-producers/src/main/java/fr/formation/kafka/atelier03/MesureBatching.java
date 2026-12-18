// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier03;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.Metric;
import org.apache.kafka.common.MetricName;
import org.apache.kafka.common.serialization.StringSerializer;

import java.util.Map;
import java.util.Properties;

/**
 * Atelier 3 - Partie B.4 : mesurer l'effet de linger.ms, batch.size et de la compression.
 *
 * Le programme envoie 100 000 messages avec plusieurs configurations et affiche, pour
 * chacune, le débit et les métriques internes du producer (taille moyenne des lots,
 * taux de compression).
 *
 * Lancement :
 *   mvn -q -pl atelier-03-producers compile exec:java \
 *       -Dexec.mainClass=fr.formation.kafka.atelier03.MesureBatching
 */
public class MesureBatching {

    private static final String TOPIC = "perf-test";
    private static final int NOMBRE = 100_000;

    public static void main(String[] args) {
        // Un message de 200 caractères, un peu répétitif comme de vraies données JSON
        String valeur = "{\"compte\":\"FR76-0000\",\"montant\":10.0,\"devise\":\"EUR\",\"statut\":\"VALIDE\"}"
                .repeat(3).substring(0, 200);

        System.out.printf("%-26s %14s %17s %18s%n", "Configuration", "Débit (msg/s)",
                "Lot moyen (oct.)", "Taille compressée");
        mesurer("linger=0, 16 Ko, aucune", "0", "16384", "none", valeur);
        mesurer("linger=20, 16 Ko, aucune", "20", "16384", "none", valeur);
        mesurer("linger=20, 256 Ko, aucune", "20", "262144", "none", valeur);
        mesurer("linger=20, 256 Ko, lz4", "20", "262144", "lz4", valeur);
        mesurer("linger=20, 256 Ko, zstd", "20", "262144", "zstd", valeur);
    }

    private static void mesurer(String nom, String linger, String batchSize, String compression, String valeur) {
        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, Parametres.BOOTSTRAP);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.LINGER_MS_CONFIG, linger);
        props.put(ProducerConfig.BATCH_SIZE_CONFIG, batchSize);
        props.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, compression);

        try (KafkaProducer<String, String> producer = new KafkaProducer<>(props)) {
            long debut = System.nanoTime();
            for (int i = 0; i < NOMBRE; i++) {
                producer.send(new ProducerRecord<>(TOPIC, valeur));   // sans clé, sans callback
            }
            producer.flush();
            double secondes = (System.nanoTime() - debut) / 1e9;

            // Les métriques du producer : les mêmes que celles exposées en JMX (atelier 9)
            double lotMoyen = metrique(producer.metrics(), "batch-size-avg");
            double taux = metrique(producer.metrics(), "compression-rate-avg");
            // compression-rate-avg = taille compressée / taille d'origine (1.0 = pas de gain)
            System.out.printf("%-26s %14.0f %17.0f %17.0f%%%n", nom, NOMBRE / secondes, lotMoyen, taux * 100);
        }
    }

    /** Lit une métrique du groupe "producer-metrics" par son nom. */
    private static double metrique(Map<MetricName, ? extends Metric> metriques, String nom) {
        for (Map.Entry<MetricName, ? extends Metric> e : metriques.entrySet()) {
            if (e.getKey().name().equals(nom) && e.getKey().group().equals("producer-metrics")) {
                Object v = e.getValue().metricValue();
                return v instanceof Double d ? d : Double.NaN;
            }
        }
        return Double.NaN;
    }
}
