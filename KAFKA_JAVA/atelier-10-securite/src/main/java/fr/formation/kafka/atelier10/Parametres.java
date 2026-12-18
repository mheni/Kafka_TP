// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier10;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.SslConfigs;

import java.util.Properties;

/**
 * Paramètres de connexion au cluster SÉCURISÉ de l'atelier 10.
 *
 * <p>L'utilisateur et son mot de passe viennent de variables d'environnement, jamais du code :
 * <pre>KAFKA_USER=alice KAFKA_PASSWORD=alice-secret mvn ...</pre>
 */
public final class Parametres {

    public static final String BOOTSTRAP = env("KAFKA_BOOTSTRAP", "localhost:9094,localhost:9194,localhost:9294");
    public static final String TOPIC = "commandes-securisees";
    public static final String GROUPE = "analytique";

    private static final String TRUSTSTORE =
            env("KAFKA_TRUSTSTORE", System.getProperty("user.home") + "/kafka-securite/certs/truststore.p12");
    private static final String MDP_TRUSTSTORE = env("KAFKA_TRUSTSTORE_PASSWORD", "formation-ssl");

    private Parametres() { }

    /** Utilisateur courant (variable KAFKA_USER). */
    public static String utilisateur() {
        String u = System.getenv("KAFKA_USER");
        if (u == null || u.isBlank()) {
            throw new IllegalStateException("Indiquez l'utilisateur : KAFKA_USER=alice KAFKA_PASSWORD=... mvn ...");
        }
        return u;
    }

    /** Propriétés de sécurité communes à tous les clients : SASL_SSL + SCRAM-SHA-512. */
    public static Properties securite() {
        String utilisateur = utilisateur();
        String mdp = env("KAFKA_PASSWORD", "");
        Properties props = new Properties();
        props.put(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG, BOOTSTRAP);
        // SASL_SSL : connexion chiffrée par TLS, puis authentification SASL
        props.put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, "SASL_SSL");
        props.put(SaslConfigs.SASL_MECHANISM, "SCRAM-SHA-512");
        // Pas de guillemets dans un mot de passe JAAS sans échappement : on reste simple ici
        props.put(SaslConfigs.SASL_JAAS_CONFIG,
                "org.apache.kafka.common.security.scram.ScramLoginModule required "
                        + "username=\"" + utilisateur + "\" password=\"" + mdp + "\";");
        // Magasin de confiance : contient le certificat de la CA qui a signé celui des nœuds
        props.put(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, "PKCS12");
        props.put(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG, TRUSTSTORE);
        props.put(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG, MDP_TRUSTSTORE);
        return props;
    }

    /** Explique en français les erreurs de sécurité les plus courantes. */
    public static String expliquer(Throwable e) {
        String classe = e.getClass().getSimpleName();
        return switch (classe) {
            case "SaslAuthenticationException" -> "AUTHENTIFICATION refusée : utilisateur inconnu ou mauvais mot de passe";
            case "SslAuthenticationException" -> "TLS refusé : certificat du serveur non reconnu (truststore ?)";
            case "TopicAuthorizationException" -> "AUTORISATION refusée sur le topic : il manque une ACL";
            case "GroupAuthorizationException" -> "AUTORISATION refusée sur le groupe de consumers : il manque une ACL";
            case "ClusterAuthorizationException" -> "AUTORISATION refusée sur le cluster : opération réservée";
            default -> classe + " : " + e.getMessage();
        };
    }

    static String env(String nom, String defaut) {
        String valeur = System.getenv(nom);
        return valeur == null || valeur.isBlank() ? defaut : valeur;
    }
}
