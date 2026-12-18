// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier02;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.NewPartitions;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.errors.TopicExistsException;

import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;

/**
 * Atelier 2 - Partie B.2 : administrer un topic par le code.
 *
 * Équivalent de : kafka-topics.sh --create / --describe / --alter
 *                 kafka-configs.sh --alter --add-config
 *
 * Lancement : mvn -q -pl atelier-02-topics compile exec:java
 */
public class GestionTopics {

    private static final String TOPIC = "atelier2-code";

    public static void main(String[] args) throws Exception {
        Properties props = new Properties();
        props.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, Parametres.BOOTSTRAP);

        try (Admin admin = Admin.create(props)) {

            // 1. Créer le topic : nom, 3 partitions, 3 copies, et un réglage propre au topic
            NewTopic nouveau = new NewTopic(TOPIC, 3, (short) 3)
                    .configs(Map.of("retention.ms", "86400000"));   // 1 jour
            try {
                admin.createTopics(List.of(nouveau)).all().get();
                System.out.println("Topic créé : " + TOPIC);
            } catch (ExecutionException e) {
                // Les erreurs du cluster arrivent "emballées" dans une ExecutionException
                if (e.getCause() instanceof TopicExistsException) {
                    System.out.println("Le topic " + TOPIC + " existe déjà : on continue.");
                } else {
                    throw e;
                }
            }

            // 2. Le décrire : partitions, leader, copies, ISR
            decrire(admin);

            // 3. Modifier un réglage : rétention à 1 heure (équivalent de --add-config)
            ConfigResource ressource = new ConfigResource(ConfigResource.Type.TOPIC, TOPIC);
            AlterConfigOp modification = new AlterConfigOp(
                    new ConfigEntry("retention.ms", "3600000"), AlterConfigOp.OpType.SET);
            admin.incrementalAlterConfigs(Map.of(ressource, List.of(modification))).all().get();

            Config config = admin.describeConfigs(List.of(ressource)).all().get().get(ressource);
            System.out.println("retention.ms vaut maintenant : " + config.get("retention.ms").value());

            // 4. Passer à 4 partitions (on ne peut qu'augmenter)
            int actuel = admin.describeTopics(List.of(TOPIC)).allTopicNames().get()
                    .get(TOPIC).partitions().size();
            if (actuel < 4) {
                admin.createPartitions(Map.of(TOPIC, NewPartitions.increaseTo(4))).all().get();
                System.out.println("Nombre de partitions augmenté à 4.");
            }
            decrire(admin);

            // 5. Lister les topics du cluster (sans les topics internes)
            System.out.println("Topics du cluster : " + admin.listTopics().names().get());
        }
    }

    /** Affiche la description du topic, comme kafka-topics.sh --describe. */
    private static void decrire(Admin admin) throws Exception {
        TopicDescription description = admin.describeTopics(List.of(TOPIC))
                .allTopicNames().get().get(TOPIC);
        System.out.println();
        System.out.println("Topic " + description.name() + " : "
                + description.partitions().size() + " partition(s)");
        for (TopicPartitionInfo p : description.partitions()) {
            System.out.printf("  Partition %d  Leader: %s  Replicas: %s  Isr: %s%n",
                    p.partition(),
                    p.leader() == null ? "aucun" : p.leader().id(),
                    ids(p.replicas()), ids(p.isr()));
        }
        System.out.println();
    }

    /** Transforme une liste de nœuds en "1,2,3". */
    private static String ids(List<Node> noeuds) {
        return noeuds.stream().map(n -> String.valueOf(n.id())).collect(Collectors.joining(","));
    }
}
