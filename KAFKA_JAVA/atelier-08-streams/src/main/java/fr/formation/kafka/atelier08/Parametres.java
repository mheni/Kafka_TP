// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier08;

import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.Topology;
import org.apache.kafka.streams.errors.StreamsUncaughtExceptionHandler;

import java.util.Properties;
import java.util.concurrent.CountDownLatch;

/** Paramètres et démarrage communs aux applications Kafka Streams de l'atelier 8. */
public final class Parametres {

    public static final String BOOTSTRAP = env("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292");

    public static final String COMMANDES = "commandes-flux";
    public static final String IMPORTANTES = "commandes-importantes";
    public static final String NB_PAR_CLIENT = "commandes-par-client";
    public static final String TOTAL_PAR_CLIENT = "total-par-client";
    public static final String PAR_MINUTE = "commandes-par-minute";

    private Parametres() { }

    /** La configuration minimale d'une application Kafka Streams. */
    public static Properties configuration(String applicationId) {
        Properties props = new Properties();
        // Identifiant de l'application : nom du groupe de consumers, préfixe des topics
        // internes et nom du répertoire d'état local. Toutes les instances d'une même
        // application partagent cet identifiant.
        props.put(StreamsConfig.APPLICATION_ID_CONFIG, applicationId);
        props.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, BOOTSTRAP);
        // Répertoire de l'état local (RocksDB). Deux instances sur la MÊME machine doivent
        // avoir chacune le leur : STATE_DIR=/tmp/kafka-streams-2 mvn ...
        props.put(StreamsConfig.STATE_DIR_CONFIG, env("STATE_DIR", "/tmp/kafka-streams"));
        // Topics internes répliqués 3 fois, comme nos topics
        props.put(StreamsConfig.REPLICATION_FACTOR_CONFIG, 3);
        // Pas de cache : chaque mise à jour est envoyée tout de suite (plus lisible en
        // formation ; en production, le cache regroupe les mises à jour d'une même clé).
        props.put(StreamsConfig.STATESTORE_CACHE_MAX_BYTES_CONFIG, 0);
        // Validation des offsets et envoi des résultats toutes les secondes
        props.put(StreamsConfig.COMMIT_INTERVAL_MS_CONFIG, 1000);
        return props;
    }

    /** Démarre l'application et attend Ctrl+C pour l'arrêter proprement. */
    public static void executer(Topology topologie, Properties props) throws InterruptedException {
        System.out.println(topologie.describe());

        KafkaStreams application = new KafkaStreams(topologie, props);
        CountDownLatch arret = new CountDownLatch(1);

        // Affiche les changements d'état : CREATED -> REBALANCING -> RUNNING...
        application.setStateListener((nouvel, ancien) ->
                System.out.println("[état] " + ancien + " -> " + nouvel));
        // Une exception non gérée arrête cette instance (au lieu de laisser un thread mort)
        application.setUncaughtExceptionHandler(e -> {
            System.err.println("Erreur fatale : " + e);
            return StreamsUncaughtExceptionHandler.StreamThreadExceptionResponse.SHUTDOWN_CLIENT;
        });
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            application.close();
            arret.countDown();
        }));

        application.start();
        arret.await();
    }

    private static String env(String nom, String defaut) {
        String valeur = System.getenv(nom);
        return valeur == null || valeur.isBlank() ? defaut : valeur;
    }
}
