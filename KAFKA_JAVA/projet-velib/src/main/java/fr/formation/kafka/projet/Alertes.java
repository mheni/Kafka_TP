// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.projet;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.errors.WakeupException;
import org.apache.kafka.common.serialization.StringDeserializer;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Properties;

/**
 * Projet Vélib - Jalon 3 : les alertes.
 *
 * <p>Lit velib-stations-vides et prévient l'utilisateur. Le TP suggérait un courriel : ici, on
 * affiche l'alerte et on l'ajoute au fichier alertes-velib.log. L'envoi (lent) est séparé de la
 * surveillance : un ralentissement ici ne retarde pas le moniteur.
 */
public final class Alertes {

    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    static String messageAlerte(JsonNode evt) {
        String heure = HEURE.format(Instant.ofEpochMilli(evt.path("horodatage").asLong()));
        String lieu = evt.path("nom").asText() + " (" + evt.path("ville").asText() + ")";
        return "vide".equals(evt.path("evenement").asText())
                ? "[" + heure + "] ALERTE : plus aucun vélo à " + lieu
                : "[" + heure + "] Fin d'alerte : des vélos sont de nouveau disponibles à " + lieu;
    }

    public static void main(String[] args) throws IOException {
        Properties props = Commun.configuration();
        props.put("group.id", "velib-alertes");
        props.put("auto.offset.reset", "latest");
        props.put("key.deserializer", StringDeserializer.class.getName());
        props.put("value.deserializer", StringDeserializer.class.getName());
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

        System.out.println("En attente d'alertes sur " + Commun.STATIONS_VIDES + ". Ctrl+C pour arrêter.");
        try (PrintWriter journal = new PrintWriter(new FileWriter("alertes-velib.log", StandardCharsets.UTF_8, true), true)) {
            consumer.subscribe(List.of(Commun.STATIONS_VIDES));
            while (true) {
                for (ConsumerRecord<String, String> m : consumer.poll(Duration.ofSeconds(1))) {
                    String texte = messageAlerte(Commun.JSON.readTree(m.value()));
                    System.out.println(texte);
                    journal.println(texte);
                }
            }
        } catch (WakeupException e) {
            // arrêt demandé par Ctrl+C
        } finally {
            consumer.close();
        }
    }
}
