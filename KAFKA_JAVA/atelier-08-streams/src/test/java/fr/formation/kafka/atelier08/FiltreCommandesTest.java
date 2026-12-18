// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier08;

import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.KeyValue;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TestOutputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Teste la topologie de FiltreCommandes SANS cluster Kafka, avec TopologyTestDriver. */
class FiltreCommandesTest {

    private TopologyTestDriver pilote;
    private TestInputTopic<String, String> entree;
    private TestOutputTopic<String, String> sortie;

    @BeforeEach
    void preparer() {
        pilote = new TopologyTestDriver(FiltreCommandes.topologie(),
                Parametres.configuration("test-filtre"));
        entree = pilote.createInputTopic(Parametres.COMMANDES, new StringSerializer(), new StringSerializer());
        sortie = pilote.createOutputTopic(Parametres.IMPORTANTES, new StringDeserializer(), new StringDeserializer());
    }

    @AfterEach
    void fermer() {
        pilote.close();
    }

    @Test
    void garde_les_grosses_commandes_et_ajoute_le_ttc() {
        entree.pipeInput("alice", "{\"id\":1,\"client\":\"alice\",\"produit\":\"Pompe\",\"montant\":15.0}");
        entree.pipeInput("bruno", "{\"id\":2,\"client\":\"bruno\",\"produit\":\"Vélo\",\"montant\":349.9}");
        entree.pipeInput("dora", "ceci n'est pas du JSON");

        List<KeyValue<String, String>> resultats = sortie.readKeyValuesToList();
        assertEquals(1, resultats.size());
        assertEquals("bruno", resultats.get(0).key);
        assertTrue(resultats.get(0).value.contains("\"montant_ttc\":419.88"));
    }
}
