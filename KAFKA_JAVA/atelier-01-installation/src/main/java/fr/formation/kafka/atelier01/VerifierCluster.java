// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier01;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.DescribeClusterResult;
import org.apache.kafka.clients.admin.QuorumInfo;
import org.apache.kafka.common.Node;

import java.util.Collection;
import java.util.Properties;
import java.util.Set;

/**
 * Atelier 1 - Partie B.1 : se connecter au cluster et afficher son état.
 *
 * Ce programme fait par le code ce que font les commandes :
 *   kafka-cluster.sh cluster-id
 *   kafka-metadata-quorum.sh describe --status
 *   kafka-topics.sh --list
 *
 * Lancement : mvn -q -pl atelier-01-installation compile exec:java
 */
public class VerifierCluster {

    public static void main(String[] args) throws Exception {
        // Adresse(s) d'entrée dans le cluster. On peut la changer sans recompiler :
        //   KAFKA_BOOTSTRAP=localhost:9292 mvn -q -pl atelier-01-installation exec:java
        String bootstrap = System.getenv().getOrDefault(
                "KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292");

        // 1. La configuration du client d'administration : une simple liste clé/valeur
        Properties config = new Properties();
        config.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap);
        config.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, 10_000);

        // 2. Création du client. "try-with-resources" le ferme automatiquement à la fin.
        try (Admin admin = Admin.create(config)) {

            // 3. Description du cluster : identifiant, contrôleur, liste des nœuds.
            //    Les appels de l'Admin API sont asynchrones : ils renvoient un "future",
            //    et .get() attend la réponse du cluster.
            DescribeClusterResult cluster = admin.describeCluster();
            String clusterId = cluster.clusterId().get();
            Node controleur = cluster.controller().get();
            Collection<Node> noeuds = cluster.nodes().get();

            System.out.println("=== Cluster ===");
            System.out.println("Identifiant du cluster : " + clusterId);
            // En mode KRaft, le "controller" renvoyé aux clients est un broker choisi
            // au hasard : le vrai contrôleur actif est le LeaderId du quorum ci-dessous.
            System.out.println("Nœud contacté pour l'administration : " + decrire(controleur));
            System.out.println("Nombre de nœuds (brokers) : " + noeuds.size());
            for (Node n : noeuds) {
                System.out.println("  - " + decrire(n));
            }

            // 4. État du quorum KRaft : l'équivalent de kafka-metadata-quorum.sh
            QuorumInfo quorum = admin.describeMetadataQuorum().quorumInfo().get();
            System.out.println();
            System.out.println("=== Quorum KRaft ===");
            System.out.println("Contrôleur actif (LeaderId) : " + quorum.leaderId());
            System.out.println("Mandat (LeaderEpoch)        : " + quorum.leaderEpoch());
            System.out.println("HighWatermark               : " + quorum.highWatermark());
            System.out.println("Votants :");
            for (QuorumInfo.ReplicaState votant : quorum.voters()) {
                long retard = quorum.highWatermark() - votant.logEndOffset();
                String role = votant.replicaId() == quorum.leaderId() ? "Leader" : "Follower";
                System.out.printf("  - nœud %d : %-8s retard = %d%n",
                        votant.replicaId(), role, Math.max(retard, 0));
            }

            // 5. Liste des topics (les topics internes, comme __consumer_offsets, sont masqués)
            Set<String> topics = admin.listTopics().names().get();
            System.out.println();
            System.out.println("=== Topics (" + topics.size() + ") ===");
            topics.stream().sorted().forEach(t -> System.out.println("  - " + t));
        }
    }

    /** Présente un nœud sous la forme "id=2 (localhost:9192)". */
    private static String decrire(Node n) {
        return "id=" + n.id() + " (" + n.host() + ":" + n.port() + ")";
    }
}
