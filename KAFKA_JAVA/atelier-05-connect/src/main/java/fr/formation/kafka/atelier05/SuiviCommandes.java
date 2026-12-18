// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier05;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Atelier 5 - Partie B.3 : lire les événements de changement publiés par Debezium.
 *
 * Chaque message du topic boutique.public.commandes décrit UN changement d'une ligne :
 *   {"before": {...} ou null, "after": {...} ou null, "op": "c|u|d|r", "source": {...}, ...}
 * Le programme les traduit en phrases. Il comprend aussi le format simplifié produit par
 * la transformation ExtractNewRecordState (étape 8 de la partie A).
 *
 * Lancement : mvn -q -pl atelier-05-connect compile exec:java
 */
public class SuiviCommandes {

    private static final String BOOTSTRAP = System.getenv().getOrDefault(
            "KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292");
    private static final String TOPIC = "boutique.public.commandes";
    private static final Map<String, String> OPERATIONS = Map.of(
            "c", "NOUVELLE", "r", "EXISTANTE", "u", "MODIFIÉE", "d", "SUPPRIMÉE");

    /** Jackson : transforme un texte JSON en arbre de nœuds (JsonNode) facile à parcourir. */
    private static final ObjectMapper JSON = new ObjectMapper();

    public static void main(String[] args) throws Exception {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, BOOTSTRAP);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "suivi-commandes");
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(TOPIC));
            System.out.println("Lecture de " + TOPIC + ". Ctrl+C pour arrêter.");
            while (true) {
                for (ConsumerRecord<String, String> m : consumer.poll(Duration.ofMillis(1000))) {
                    traiter(m.key(), m.value());
                }
            }
        }
    }

    static void traiter(String cle, String valeur) throws Exception {
        if (valeur == null) {
            // Tombstone : message sans valeur, envoyé après une suppression pour la compaction
            System.out.println("  (tombstone pour la clé " + cle + ")");
            return;
        }
        JsonNode evt = JSON.readTree(valeur);

        if (!evt.has("op")) {
            // Format simplifié (ExtractNewRecordState) : la ligne elle-même, à plat
            String op = evt.path("__op").asText("?");
            System.out.println("[" + OPERATIONS.getOrDefault(op, op) + "] " + decrire(evt));
            return;
        }

        String op = evt.get("op").asText();
        JsonNode avant = evt.get("before");
        JsonNode apres = evt.get("after");
        // ts_ms de "source" : l'heure du changement dans la base (en millisecondes)
        long delai = evt.get("ts_ms").asLong() - evt.get("source").get("ts_ms").asLong();

        switch (op) {
            case "c", "r" -> System.out.println("[" + OPERATIONS.get(op) + "] " + decrire(apres));
            case "u" -> {
                List<String> changes = new ArrayList<>();
                Iterator<String> colonnes = apres.fieldNames();
                while (colonnes.hasNext()) {
                    String col = colonnes.next();
                    if (avant != null && !avant.isNull() && !avant.path(col).equals(apres.get(col))) {
                        changes.add(col + ": " + avant.path(col).asText() + " -> " + apres.get(col).asText());
                    }
                }
                System.out.println("[MODIFIÉE] commande " + apres.get("id").asInt() + " : "
                        + (changes.isEmpty() ? "aucun changement visible" : String.join(", ", changes)));
            }
            case "d" -> System.out.println("[SUPPRIMÉE] " + decrire(avant));
            default -> System.out.println("[" + op + "] " + valeur);
        }
        System.out.println("           (capté par Debezium " + delai + " ms après le changement dans la base)");
    }

    /** Résumé d'une ligne de la table commandes. */
    private static String decrire(JsonNode l) {
        return "commande " + l.path("id").asInt() + " : " + l.path("client").asText() + ", « "
                + l.path("produit").asText() + " », " + l.path("montant").asText() + " €, "
                + l.path("statut").asText();
    }
}
