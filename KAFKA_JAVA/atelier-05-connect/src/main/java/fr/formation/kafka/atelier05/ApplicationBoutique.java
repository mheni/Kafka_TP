// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier05;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Random;

/**
 * Atelier 5 - Partie B.2 : une application qui écrit dans PostgreSQL, sans rien savoir de Kafka.
 *
 * Toutes les 2 secondes, elle enregistre une nouvelle commande ; une fois sur trois,
 * elle passe aussi une commande existante au statut PAYEE. Debezium capte chaque
 * changement et le publie dans Kafka.
 *
 * Lancement : mvn -q -pl atelier-05-connect compile exec:java \
 *                 -Dexec.mainClass=fr.formation.kafka.atelier05.ApplicationBoutique [-Dexec.args="10"]
 */
public class ApplicationBoutique {

    // Connexion avec l'utilisateur de l'APPLICATION (pas celui de Debezium)
    private static final String URL = System.getenv().getOrDefault(
            "BOUTIQUE_JDBC_URL", "jdbc:postgresql://localhost:5432/boutique");
    private static final String UTILISATEUR = "boutique_app";
    private static final String MOT_DE_PASSE = "app_mdp";

    private static final List<String> CLIENTS = List.of("alice", "bruno", "chloe", "dora", "elias", "farah");
    private static final List<String> PRODUITS = List.of("Vélo de ville", "Casque", "Antivol",
            "Lumière avant", "Pompe", "Sacoche");
    private static final double[] PRIX = {349.90, 59.00, 24.50, 19.90, 15.00, 39.90};

    public static void main(String[] args) throws Exception {
        int maximum = args.length > 0 ? Integer.parseInt(args[0]) : 0;   // 0 = sans fin
        Random hasard = new Random();

        // try-with-resources : la connexion et les requêtes préparées sont fermées à la fin.
        // Par défaut, JDBC valide chaque requête aussitôt (mode "autocommit").
        try (Connection conn = DriverManager.getConnection(URL, UTILISATEUR, MOT_DE_PASSE);
             PreparedStatement insertion = conn.prepareStatement(
                     "INSERT INTO commandes (client, produit, montant) VALUES (?, ?, ?) RETURNING id");
             PreparedStatement paiement = conn.prepareStatement(
                     "UPDATE commandes SET statut = 'PAYEE' WHERE id = ("
                             + " SELECT id FROM commandes WHERE statut = 'NOUVELLE' ORDER BY random() LIMIT 1"
                             + ") RETURNING id")) {

            System.out.println("Connecté à PostgreSQL. Ctrl+C pour arrêter.");
            for (int numero = 1; maximum == 0 || numero <= maximum; numero++) {
                String client = CLIENTS.get(hasard.nextInt(CLIENTS.size()));
                int p = hasard.nextInt(PRODUITS.size());

                // Les "?" sont remplacés par les valeurs : jamais de concaténation de texte
                // dans une requête SQL (risque d'injection SQL)
                insertion.setString(1, client);
                insertion.setString(2, PRODUITS.get(p));
                insertion.setBigDecimal(3, java.math.BigDecimal.valueOf(PRIX[p]));
                try (ResultSet rs = insertion.executeQuery()) {     // RETURNING renvoie une ligne
                    rs.next();
                    System.out.printf("INSERT commande %d : %s achète « %s » (%.2f €)%n",
                            rs.getInt("id"), client, PRODUITS.get(p), PRIX[p]);
                }

                if (numero % 3 == 0) {
                    try (ResultSet rs = paiement.executeQuery()) {
                        if (rs.next()) {
                            System.out.printf("UPDATE commande %d : statut NOUVELLE -> PAYEE%n", rs.getInt("id"));
                        }
                    }
                }
                Thread.sleep(2000);
            }
        }
        System.out.println("Application arrêtée.");
    }
}
