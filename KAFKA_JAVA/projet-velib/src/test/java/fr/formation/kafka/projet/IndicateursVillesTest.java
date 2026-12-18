// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.projet;

import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Vérifie que les indicateurs restent exacts quand une station change d'état. */
class IndicateursVillesTest {

    static String station(int numero, String ville, int velos, int places) {
        return "{\"number\":" + numero + ",\"contract_name\":\"" + ville + "\",\"available_bikes\":" + velos
                + ",\"available_bike_stands\":" + (places - velos) + ",\"bike_stands\":" + places + ",\"status\":\"OPEN\"}";
    }

    @Test
    void indicateurs_mis_a_jour_sans_double_comptage() {
        Properties props = new Properties();
        props.put("application.id", "test-indicateurs");
        props.put("bootstrap.servers", "inutile:9092");
        props.put("statestore.cache.max.bytes", 0);
        try (TopologyTestDriver pilote = new TopologyTestDriver(IndicateursVilles.topologie(), props)) {
            TestInputTopic<String, String> entree = pilote.createInputTopic(
                    Commun.STATIONS, new StringSerializer(), new StringSerializer());
            entree.pipeInput("lyon-1", station(1, "lyon", 5, 10));
            entree.pipeInput("lyon-2", station(2, "lyon", 3, 10));
            entree.pipeInput("lyon-1", station(1, "lyon", 0, 10));   // la station 1 se vide

            Map<String, String> resultats = pilote.createOutputTopic(Commun.INDICATEURS,
                    new StringDeserializer(), new StringDeserializer()).readKeyValuesToMap();
            String lyon = resultats.get("lyon");
            // 2 stations (et non 3), 3 vélos (et non 8), 1 station vide
            assertTrue(lyon.contains("\"stations\":2"), lyon);
            assertTrue(lyon.contains("\"velos\":3"), lyon);
            assertTrue(lyon.contains("\"stations_vides\":1"), lyon);
            assertEquals(1, resultats.size());
        }
    }
}
