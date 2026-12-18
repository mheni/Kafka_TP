// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier08;

import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.KeyValue;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.Topology;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.Grouped;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.kstream.TimeWindows;

import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Atelier 8 - Partie B.4 : agrégation par FENÊTRE de temps.
 *
 * <p>Nombre de commandes de chaque client par minute (fenêtres fixes, dites "tumbling").
 * Clé de sortie : "client@HH:mm" (début de la fenêtre).
 */
public final class CommandesParMinute {

    private static final DateTimeFormatter HEURE =
            DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    public static Topology topologie() {
        StreamsBuilder builder = new StreamsBuilder();

        builder.stream(Parametres.COMMANDES, Consumed.with(Serdes.String(), Serdes.String()))
                .filter((client, valeur) -> client != null)
                .groupByKey(Grouped.with(Serdes.String(), Serdes.String()))
                // Fenêtres d'une minute ; un message en retard de 10 s au plus est encore accepté
                .windowedBy(TimeWindows.ofSizeAndGrace(Duration.ofMinutes(1), Duration.ofSeconds(10)))
                .count()
                // La clé devient Windowed<String> : le client + la fenêtre
                .toStream()
                .map((fenetre, nombre) -> KeyValue.pair(
                        fenetre.key() + "@" + HEURE.format(fenetre.window().startTime()), nombre))
                .peek((cle, nombre) -> System.out.println("  " + cle + " : " + nombre))
                .to(Parametres.PAR_MINUTE, Produced.with(Serdes.String(), Serdes.Long()));

        return builder.build();
    }

    public static void main(String[] args) throws InterruptedException {
        Parametres.executer(topologie(), Parametres.configuration("commandes-par-minute-app"));
    }
}
