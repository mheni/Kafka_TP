// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier06;

import io.confluent.kafka.schemaregistry.avro.AvroSchema;
import io.confluent.kafka.schemaregistry.client.CachedSchemaRegistryClient;
import io.confluent.kafka.schemaregistry.client.SchemaMetadata;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClient;

import java.util.List;

/**
 * Atelier 6 - Partie B.2 : administrer Schema Registry par le code.
 *
 *   sans argument                          : liste les sujets, leurs versions, le mode
 *   tester commande-v3-incompatible.avsc   : teste la compatibilité d'un schéma
 *   mode FULL                              : change le mode de compatibilité du sujet
 *
 * Lancement : mvn -q -pl atelier-06-schema-registry compile exec:java [-Dexec.args="tester commande-v2.avsc"]
 */
public class GestionSchemas {

    public static void main(String[] args) throws Exception {
        // Le client du registre ; 100 = nombre de schémas gardés en cache
        SchemaRegistryClient client = new CachedSchemaRegistryClient(Parametres.REGISTRY_URL, 100);

        if (args.length >= 2 && args[0].equals("tester")) {
            AvroSchema candidat = new AvroSchema(Parametres.lireSchema(args[1]));
            boolean compatible = client.testCompatibility(Parametres.SUJET, candidat);
            System.out.println(args[1] + " est " + (compatible ? "COMPATIBLE" : "INCOMPATIBLE")
                    + " avec la dernière version de " + Parametres.SUJET);

        } else if (args.length >= 2 && args[0].equals("mode")) {
            String nouveau = client.updateCompatibility(Parametres.SUJET, args[1]);
            System.out.println("Mode de compatibilité de " + Parametres.SUJET + " : " + nouveau);

        } else {
            // null = mode global, appliqué aux sujets qui n'ont pas de mode propre
            System.out.println("Mode de compatibilité global : " + client.getCompatibility(null));
            for (String sujet : client.getAllSubjects()) {
                List<Integer> versions = client.getAllVersions(sujet);
                SchemaMetadata derniere = client.getLatestSchemaMetadata(sujet);
                String schema = derniere.getSchema();
                System.out.println();
                System.out.println("Sujet " + sujet + " : versions " + versions);
                System.out.println("  dernière version : " + derniere.getVersion()
                        + ", identifiant de schéma : " + derniere.getId());
                System.out.println("  schéma : " + schema.substring(0, Math.min(120, schema.length())) + "...");
            }
        }
    }
}
