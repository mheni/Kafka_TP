// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier07;

import com.fasterxml.jackson.databind.JsonNode;

import java.net.InetAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

/**
 * Atelier 7 - Partie B.4 : consommer des messages avec l'API v2 de REST Proxy.
 *
 * <p>Argument : [nom de l'instance]. Le cycle de vie d'un consumer REST :
 * <ol>
 *   <li>créer une instance de consumer dans un groupe : POST /consumers/{groupe}</li>
 *   <li>l'abonner à un topic : POST .../subscription</li>
 *   <li>lire les messages, en boucle : GET .../records</li>
 *   <li>valider les offsets : POST .../offsets</li>
 *   <li>supprimer l'instance (Ctrl+C) : DELETE /consumers/{groupe}/instances/{nom}</li>
 * </ol>
 */
public final class ConsumerRest {

    private static volatile boolean actif = true;

    public static void main(String[] args) throws Exception {
        String nom = args.length > 0 ? args[0] : "java-" + InetAddress.getLocalHost().getHostName();
        String instance = "/consumers/" + Parametres.GROUPE + "/instances/" + nom;
        ClientRest rest = new ClientRest(Parametres.REST_URL);

        // 1. Créer l'instance. Elle vit dans la mémoire de REST Proxy, pas dans ce programme.
        try {
            rest.appeler("POST", "/consumers/" + Parametres.GROUPE, Map.of(
                    "name", nom,
                    "format", "json",                // les valeurs sont du JSON
                    "auto.offset.reset", "earliest",
                    "auto.commit.enable", "false"),  // on valide nous-mêmes, après traitement
                    ClientRest.V2, null);
        } catch (ClientRest.ErreurRest e) {
            if (e.code == 40902) {  // une instance de ce nom existe déjà dans le groupe
                System.out.println("L'instance " + nom + " existe déjà : choisissez un autre nom,"
                        + " ou attendez qu'elle expire (5 min).");
                System.exit(1);
            }
            throw e;
        }

        // Ctrl+C : on arrête la boucle, puis on attend que l'instance soit supprimée.
        CountDownLatch termine = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            actif = false;
            try {
                termine.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));

        try {
            // 2. S'abonner au topic
            rest.appeler("POST", instance + "/subscription",
                    Map.of("topics", List.of(Parametres.TOPIC)), ClientRest.V2, null);
            System.out.println("Instance " + nom + " du groupe " + Parametres.GROUPE
                    + ", abonnée à " + Parametres.TOPIC + ". Ctrl+C pour arrêter.");

            while (actif) {
                // 3. Lire. Les premiers appels renvoient souvent [] : le consumer rejoint
                //    le groupe et reçoit ses partitions en arrière-plan.
                JsonNode messages = rest.appeler("GET", instance + "/records?timeout=3000",
                        null, null, ClientRest.V2_JSON);
                for (JsonNode m : messages) {
                    JsonNode v = m.path("value");
                    System.out.printf("partition %d offset %4d | clé %-6s | commande %d : %s, %s €%n",
                            m.path("partition").asInt(), m.path("offset").asLong(), m.path("key").asText(),
                            v.path("id").asInt(), v.path("produit").asText(), v.path("montant").asText());
                }
                if (messages.size() > 0) {
                    // 4. Valider : un corps vide valide tous les messages déjà lus par l'instance.
                    rest.appeler("POST", instance + "/offsets", Map.of(), ClientRest.V2, null);
                }
            }
        } finally {
            // 5. Supprimer l'instance : ses partitions sont aussitôt redistribuées dans le groupe.
            try {
                rest.appeler("DELETE", instance, null, ClientRest.V2, null);
                System.out.println("Instance " + nom + " supprimée");
            } catch (Exception e) {
                System.out.println("Suppression impossible : " + e.getMessage());
            }
            termine.countDown();
        }
    }
}
