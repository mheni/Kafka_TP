// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.projet;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.common.utils.Bytes;
import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.KeyValue;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.Topology;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.Grouped;
import org.apache.kafka.streams.kstream.KTable;
import org.apache.kafka.streams.kstream.Materialized;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.state.KeyValueStore;

import java.util.Properties;
import java.util.concurrent.CountDownLatch;

/**
 * Projet Vélib - Jalon 5 : les indicateurs par ville, avec Kafka Streams.
 *
 * <p>velib-stations est lu comme une TABLE (dernier état de chaque station). On la regroupe par
 * ville et on agrège : à chaque mise à jour d'une station, Kafka Streams RETIRE l'ancienne valeur
 * (subtractor) et AJOUTE la nouvelle (adder). Les indicateurs restent donc exacts en continu.
 * Résultat : velib-indicateurs-villes (clé : la ville).
 */
public final class IndicateursVilles {

    static final String ZERO = "{\"stations\":0,\"velos\":0,\"places_libres\":0,\"emplacements\":0,\"stations_vides\":0}";

    public static Topology topologie() {
        StreamsBuilder builder = new StreamsBuilder();

        KTable<String, String> stations = builder
                .table(Commun.STATIONS, Consumed.with(Serdes.String(), Serdes.String()))
                .filter((cle, valeur) -> valide(valeur));

        KTable<String, String> parVille = stations
                // Nouvelle clé : la ville -> Kafka Streams crée un topic de repartition
                .groupBy((cle, valeur) -> KeyValue.pair(ville(valeur), valeur),
                        Grouped.with(Serdes.String(), Serdes.String()))
                .aggregate(
                        () -> ZERO,
                        (ville, station, cumul) -> modifier(cumul, station, +1),   // adder
                        (ville, station, cumul) -> modifier(cumul, station, -1),   // subtractor
                        Materialized.<String, String, KeyValueStore<Bytes, byte[]>>as("indicateurs-par-ville")
                                .withValueSerde(Serdes.String()));

        parVille.toStream()
                .mapValues(IndicateursVilles::ajouterTaux)
                .peek((ville, indicateurs) -> System.out.println(ville + " : " + indicateurs))
                .to(Commun.INDICATEURS, Produced.with(Serdes.String(), Serdes.String()));
        return builder.build();
    }

    static boolean valide(String valeur) {
        try {
            Commun.lireStation(valeur);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static String ville(String valeur) {
        return Commun.lireStation(valeur).path("contract_name").asText().toLowerCase();
    }

    /** Ajoute (sens = +1) ou retire (sens = -1) une station des indicateurs d'une ville. */
    static String modifier(String cumul, String valeur, int sens) {
        ObjectNode c = Commun.lireObjet(cumul);
        JsonNode s = Commun.lireStation(valeur);
        c.put("stations", c.path("stations").asInt() + sens);
        c.put("velos", c.path("velos").asInt() + sens * s.path("available_bikes").asInt());
        c.put("places_libres", c.path("places_libres").asInt() + sens * s.path("available_bike_stands").asInt());
        c.put("emplacements", c.path("emplacements").asInt() + sens * s.path("bike_stands").asInt());
        c.put("stations_vides", c.path("stations_vides").asInt() + (Commun.estVide(s) ? sens : 0));
        return c.toString();
    }

    static String ajouterTaux(String cumul) {
        ObjectNode c = Commun.lireObjet(cumul);
        int emplacements = c.path("emplacements").asInt();
        c.put("taux_remplissage", emplacements == 0 ? 0.0
                : Math.round(1000.0 * c.path("velos").asInt() / emplacements) / 1000.0);
        return c.toString();
    }

    public static void main(String[] args) throws InterruptedException {
        Properties props = Commun.configuration();
        props.put(StreamsConfig.APPLICATION_ID_CONFIG, "velib-indicateurs-streams");
        props.put(StreamsConfig.REPLICATION_FACTOR_CONFIG, 3);
        props.put(StreamsConfig.PROCESSING_GUARANTEE_CONFIG, StreamsConfig.EXACTLY_ONCE_V2);
        props.put(StreamsConfig.COMMIT_INTERVAL_MS_CONFIG, 10000);   // indicateurs publiés toutes les 10 s
        props.put("auto.offset.reset", "earliest");

        Topology topologie = topologie();
        System.out.println(topologie.describe());
        KafkaStreams application = new KafkaStreams(topologie, props);
        CountDownLatch arret = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            application.close();
            arret.countDown();
        }));
        application.start();
        arret.await();
    }
}
