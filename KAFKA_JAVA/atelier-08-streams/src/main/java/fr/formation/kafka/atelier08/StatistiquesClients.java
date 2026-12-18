// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier08;

import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.common.utils.Bytes;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.Topology;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.Grouped;
import org.apache.kafka.streams.kstream.KGroupedStream;
import org.apache.kafka.streams.kstream.KTable;
import org.apache.kafka.streams.kstream.Materialized;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.state.KeyValueStore;

import java.util.Properties;

/**
 * Atelier 8 - Partie B.3 : traitement AVEC état avec Kafka Streams.
 *
 * <p>Pour chaque client : le nombre de commandes (commandes-par-client) et le montant
 * cumulé (total-par-client). Les résultats sont des KTable : une valeur par clé, mise à jour.
 */
public final class StatistiquesClients {

    public static Topology topologie() {
        StreamsBuilder builder = new StreamsBuilder();

        KGroupedStream<String, String> parClient = builder
                .stream(Parametres.COMMANDES, Consumed.with(Serdes.String(), Serdes.String()))
                .filter((client, valeur) -> client != null && Json.lire(valeur) != null)
                // Regrouper par clé : la clé est déjà le client, pas de redistribution nécessaire
                .groupByKey(Grouped.with(Serdes.String(), Serdes.String()));

        // 1. Compter : le résultat est une table client -> nombre, gardée dans un "state store"
        KTable<String, Long> nombre = parClient.count(
                Materialized.<String, Long, KeyValueStore<Bytes, byte[]>>as("nb-par-client")
                        .withValueSerde(Serdes.Long()));

        // 2. Agréger : valeur initiale, puis fonction (client, commande, total) -> nouveau total
        KTable<String, Double> total = parClient.aggregate(
                () -> 0.0,
                (client, valeur, cumul) -> Math.round((cumul + Json.montant(valeur)) * 100) / 100.0,
                Materialized.<String, Double, KeyValueStore<Bytes, byte[]>>as("cumul-par-client")
                        .withValueSerde(Serdes.Double()));

        // Chaque mise à jour des tables est envoyée dans un topic (compacté)
        nombre.toStream().to(Parametres.NB_PAR_CLIENT, Produced.with(Serdes.String(), Serdes.Long()));
        total.toStream()
                .peek((client, cumul) -> System.out.println("  " + client + " : " + cumul + " €"))
                .to(Parametres.TOTAL_PAR_CLIENT, Produced.with(Serdes.String(), Serdes.Double()));

        return builder.build();
    }

    public static void main(String[] args) throws InterruptedException {
        Properties props = Parametres.configuration("statistiques-clients");
        // Exactement une fois : lecture, mise à jour de l'état et écriture des résultats
        // forment une transaction Kafka. Une commande n'est jamais comptée deux fois.
        props.put(StreamsConfig.PROCESSING_GUARANTEE_CONFIG, StreamsConfig.EXACTLY_ONCE_V2);
        Parametres.executer(topologie(), props);
    }
}
