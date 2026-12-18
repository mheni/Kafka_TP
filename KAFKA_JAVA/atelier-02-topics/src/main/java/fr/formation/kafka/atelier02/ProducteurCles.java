// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier02;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.common.utils.Utils;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Atelier 2 - Partie B.3 : prévoir la partition d'une clé, puis le vérifier.
 *
 * Pour chaque clé, le programme :
 *   1. calcule lui-même la partition attendue : murmur2(clé) modulo nombre de partitions ;
 *   2. envoie des messages avec cette clé et relève la partition réellement choisie.
 * À la fin, il envoie un "tombstone" (valeur nulle) dans le topic compacté etat-stations.
 *
 * Lancement :
 *   mvn -q -pl atelier-02-topics compile exec:java -Dexec.mainClass=fr.formation.kafka.atelier02.ProducteurCles
 */
public class ProducteurCles {

    private static final String TOPIC = "commandes";

    public static void main(String[] args) throws Exception {
        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, Parametres.BOOTSTRAP);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());

        // Clé -> partitions réellement utilisées. TreeMap/TreeSet : affichage trié.
        // "synchronized" car le callback s'exécute dans un autre fil (thread) que main.
        Map<String, Set<Integer>> observees = new TreeMap<>();

        try (KafkaProducer<String, String> producer = new KafkaProducer<>(props)) {
            // Le producer connaît le nombre de partitions grâce aux métadonnées du cluster
            int nbPartitions = producer.partitionsFor(TOPIC).size();
            System.out.println("Le topic " + TOPIC + " a " + nbPartitions + " partition(s).");

            for (int i = 1; i <= 3; i++) {                 // 3 messages par clé
                for (int c = 1; c <= 5; c++) {             // 5 clés : client-1 ... client-5
                    String cle = "client-" + c;
                    String valeur = "message " + i + " de " + cle;
                    // send() asynchrone avec callback : la lambda est appelée à la réponse du broker
                    producer.send(new ProducerRecord<>(TOPIC, cle, valeur), (meta, erreur) -> {
                        if (erreur != null) {
                            System.err.println("Échec pour " + cle + " : " + erreur.getMessage());
                            return;
                        }
                        synchronized (observees) {
                            observees.computeIfAbsent(cle, k -> new TreeSet<>()).add(meta.partition());
                        }
                    });
                }
            }
            producer.flush();   // attendre tous les accusés de réception

            System.out.println();
            System.out.println("Clé        Partition calculée   Partition(s) observée(s)");
            for (Map.Entry<String, Set<Integer>> e : observees.entrySet()) {
                System.out.printf("%-10s %-20d %s%n",
                        e.getKey(), partitionAttendue(e.getKey(), nbPartitions), e.getValue());
            }

            // Tombstone : une clé avec une valeur nulle demande la suppression de cette clé
            // lors de la prochaine compaction du topic etat-stations (étape 8.2).
            producer.send(new ProducerRecord<>("etat-stations", "station-2", null)).get();
            System.out.println();
            System.out.println("Tombstone envoyé pour station-2 dans etat-stations.");
        }
    }

    /**
     * Le calcul du partitionneur Java par défaut pour une clé non nulle :
     * empreinte murmur2 des octets de la clé, rendue positive, modulo le nombre de partitions.
     */
    static int partitionAttendue(String cle, int nbPartitions) {
        byte[] octets = cle.getBytes(StandardCharsets.UTF_8);   // ce que fait StringSerializer
        return Utils.toPositive(Utils.murmur2(octets)) % nbPartitions;
    }
}
