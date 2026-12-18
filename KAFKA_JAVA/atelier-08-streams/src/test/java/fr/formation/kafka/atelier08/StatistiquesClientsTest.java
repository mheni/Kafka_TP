// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier08;

import org.apache.kafka.common.serialization.DoubleDeserializer;
import org.apache.kafka.common.serialization.LongDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Teste les agrégations de StatistiquesClients, sans cluster. */
class StatistiquesClientsTest {

    @Test
    void compte_et_cumule_par_client() {
        try (TopologyTestDriver pilote = new TopologyTestDriver(StatistiquesClients.topologie(),
                Parametres.configuration("test-stats"))) {
            TestInputTopic<String, String> entree = pilote.createInputTopic(
                    Parametres.COMMANDES, new StringSerializer(), new StringSerializer());
            entree.pipeInput("alice", "{\"montant\":15.0}");
            entree.pipeInput("alice", "{\"montant\":59.0}");
            entree.pipeInput("bruno", "{\"montant\":24.5}");

            // readKeyValuesToMap garde la DERNIÈRE valeur de chaque clé, comme une table
            Map<String, Long> nombres = pilote.createOutputTopic(Parametres.NB_PAR_CLIENT,
                    new StringDeserializer(), new LongDeserializer()).readKeyValuesToMap();
            Map<String, Double> totaux = pilote.createOutputTopic(Parametres.TOTAL_PAR_CLIENT,
                    new StringDeserializer(), new DoubleDeserializer()).readKeyValuesToMap();

            assertEquals(2L, nombres.get("alice"));
            assertEquals(1L, nombres.get("bruno"));
            assertEquals(74.0, totaux.get("alice"));
        }
    }
}
