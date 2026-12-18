// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier06;

import io.confluent.kafka.serializers.KafkaAvroSerializer;
import org.apache.avro.Schema;
import org.apache.avro.generic.GenericData;
import org.apache.avro.generic.GenericRecord;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.errors.SerializationException;
import org.apache.kafka.common.serialization.StringSerializer;

import java.util.List;
import java.util.Properties;
import java.util.Random;

/**
 * Atelier 6 - Partie B.3 : un producer qui envoie des commandes au format Avro.
 *
 * Le schéma est lu dans un fichier .avsc. À l'envoi, le sérialiseur :
 *   1. enregistre le schéma dans Schema Registry (s'il n'y est pas encore) ;
 *   2. vérifie que la commande respecte le schéma ;
 *   3. écrit : 1 octet "magique" (0) + l'identifiant du schéma (4 octets) + les données Avro.
 *
 * Lancement : mvn -q -pl atelier-06-schema-registry compile exec:java \
 *                 -Dexec.mainClass=fr.formation.kafka.atelier06.ProducteurAvro -Dexec.args="commande-v1.avsc 5"
 */
public class ProducteurAvro {

    private static final Random HASARD = new Random();

    public static void main(String[] args) throws Exception {
        String fichier = args.length > 0 ? args[0] : "commande-v1.avsc";
        int nombre = args.length > 1 ? Integer.parseInt(args[1]) : 5;

        // Le schéma Avro, "compilé" à partir du texte JSON du fichier .avsc
        Schema schema = new Schema.Parser().parse(Parametres.lireSchema(fichier));
        System.out.println("Schéma " + fichier + " : champs "
                + schema.getFields().stream().map(Schema.Field::name).toList());

        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, Parametres.BOOTSTRAP);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        // Le sérialiseur Avro de Confluent et l'adresse du registre
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, KafkaAvroSerializer.class.getName());
        props.put("schema.registry.url", Parametres.REGISTRY_URL);
        props.put("auto.register.schemas", "true");   // valeur par défaut, écrite pour être visible

        try (KafkaProducer<String, GenericRecord> producer = new KafkaProducer<>(props)) {
            for (int numero = 1; numero <= nombre; numero++) {
                GenericRecord commande = creerCommande(schema, numero);
                try {
                    // La sérialisation a lieu DANS send(), avant l'envoi : un schéma refusé par le
                    // registre ou une commande invalide provoque une exception immédiate
                    RecordMetadata meta = producer.send(
                            new ProducerRecord<>(Parametres.TOPIC, String.valueOf(numero), commande)).get();
                    System.out.printf("Envoyé : %s  (partition %d, offset %d)%n",
                            commande, meta.partition(), meta.offset());
                } catch (SerializationException e) {
                    System.out.println("Envoi refusé : " + e.getMessage());
                    if (e.getCause() != null) {
                        System.out.println("  cause : " + e.getCause().getMessage());
                    }
                    return;
                }
            }
        }
    }

    /**
     * Construit une commande "générique" : un enregistrement Avro dont on remplit les champs
     * par leur nom. Les champs qui n'existent pas dans le schéma ne sont pas remplis.
     */
    private static GenericRecord creerCommande(Schema schema, int numero) {
        GenericRecord c = new GenericData.Record(schema);
        c.put("id", numero);
        c.put("client", choisir(List.of("alice", "bruno", "chloe", "dora")));
        c.put("produit", choisir(List.of("Vélo de ville", "Casque", "Antivol")));
        c.put("montant", choisir(List.of(349.90, 59.00, 24.50)));
        if (schema.getField("devise") != null) {
            c.put("devise", choisir(List.of("EUR", "USD")));
        }
        if (schema.getField("ville") != null) {
            c.put("ville", choisir(List.of("Tunis", "Lyon", "Toulouse")));
        }
        return c;
    }

    private static <T> T choisir(List<T> valeurs) {
        return valeurs.get(HASARD.nextInt(valeurs.size()));
    }
}
