// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier08;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.Topology;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.KStream;
import org.apache.kafka.streams.kstream.Produced;

/**
 * Atelier 8 - Partie B.2 : traitement SANS état avec Kafka Streams.
 *
 * <p>commandes-flux -> filtre (100 € ou plus) -> ajout du montant TTC -> commandes-importantes
 */
public final class FiltreCommandes {

    static final double SEUIL = 100.0;
    static final double TVA = 0.20;

    /** La topologie : le graphe des traitements, séparé du démarrage pour pouvoir la tester. */
    public static Topology topologie() {
        StreamsBuilder builder = new StreamsBuilder();

        // Source : un KStream, c'est-à-dire un flux d'événements (clé = client, valeur = JSON)
        KStream<String, String> commandes = builder.stream(Parametres.COMMANDES,
                Consumed.with(Serdes.String(), Serdes.String()));

        commandes
                // Décoder le JSON ; les messages illisibles deviennent null...
                .mapValues(Json::lire)
                // ... et sont écartés, comme les petites commandes
                .filter((client, commande) -> commande != null
                        && commande.path("montant").asDouble() >= SEUIL)
                // Enrichir : ajouter le montant TTC
                .mapValues(FiltreCommandes::ajouterTtc)
                // Observer sans modifier (utile pour déboguer)
                .peek((client, valeur) -> System.out.println("  " + client + " -> " + valeur))
                // Puits : écrire dans le topic de sortie, avec la même clé
                .to(Parametres.IMPORTANTES, Produced.with(Serdes.String(), Serdes.String()));

        return builder.build();
    }

    static String ajouterTtc(ObjectNode commande) {
        ObjectNode enrichie = commande.deepCopy();
        double ttc = Math.round(commande.path("montant").asDouble() * (1 + TVA) * 100) / 100.0;
        enrichie.put("montant_ttc", ttc);
        return Json.ecrire(enrichie);
    }

    public static void main(String[] args) throws InterruptedException {
        Parametres.executer(topologie(), Parametres.configuration("filtre-commandes"));
    }
}
