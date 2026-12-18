// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.projet;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.confluent.kafka.serializers.KafkaAvroSerializer;
import org.apache.avro.Schema;
import org.apache.avro.generic.GenericData;
import org.apache.avro.generic.GenericRecord;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Random;

/**
 * Projet Vélib - Jalon 1 : le collecteur.
 *
 * <p>Interroge l'API JCDecaux à intervalle régulier et publie l'état de chaque station dans
 * velib-stations (clé : "ville-numéro").
 * <pre>
 *   JCDECAUX_API_KEY=... mvn ... -Dexec.args=""                     toutes les villes, toutes les 60 s
 *   JCDECAUX_API_KEY=... JCDECAUX_CONTRACT=lyon mvn ...              une seule ville
 *   mvn ... -Dexec.args="--simulation"                               sans clé ni Internet
 *   mvn ... -Dexec.args="--simulation --avro"                        publie aussi en Avro (jalon 4)
 * </pre>
 */
public final class Collecteur {

    private static final String API = "https://api.jcdecaux.com/vls/v1/stations";

    /** Fait évoluer les stations du fichier d'exemple, comme le ferait la réalité. */
    static final class Simulation {
        private final List<ObjectNode> stations = new ArrayList<>();
        private final Random hasard;

        Simulation(long graine) {
            hasard = new Random(graine);
            try {
                for (JsonNode s : Commun.JSON.readTree(Commun.ressource("donnees/stations-exemple.json"))) {
                    stations.add((ObjectNode) s);
                }
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        List<ObjectNode> lire() {
            long maintenant = System.currentTimeMillis();
            int[] variations = {-3, -2, -1, -1, 1, 1, 2, 3};
            List<ObjectNode> copie = new ArrayList<>();
            for (ObjectNode s : stations) {
                if (hasard.nextDouble() < 0.4) {   // 40 % des stations bougent à chaque appel
                    int places = s.path("bike_stands").asInt();
                    int velos = Math.min(Math.max(s.path("available_bikes").asInt()
                            + variations[hasard.nextInt(variations.length)], 0), places);
                    if (velos != s.path("available_bikes").asInt()) {
                        s.put("available_bikes", velos);
                        s.put("available_bike_stands", places - velos);
                        s.put("last_update", maintenant);
                    }
                }
                copie.add(s.deepCopy());
            }
            return copie;
        }
    }

    static List<ObjectNode> lireApi(HttpClient http, String cleApi, String contrat) throws IOException, InterruptedException {
        String url = API + "?apiKey=" + cleApi + (contrat == null ? "" : "&contract=" + contrat);
        HttpResponse<String> reponse = http.send(HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20)).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (reponse.statusCode() != 200) {
            throw new IOException("HTTP " + reponse.statusCode() + " : " + reponse.body());
        }
        List<ObjectNode> stations = new ArrayList<>();
        for (JsonNode s : (ArrayNode) Commun.JSON.readTree(reponse.body())) {
            stations.add((ObjectNode) s);
        }
        return stations;
    }

    /** Convertit une station de l'API en enregistrement du schéma EtatStation. */
    static GenericRecord pourAvro(Schema schema, JsonNode s) {
        GenericRecord r = new GenericData.Record(schema);
        r.put("contract_name", s.path("contract_name").asText());
        r.put("number", s.path("number").asInt());
        r.put("name", s.path("name").asText(""));
        r.put("address", s.path("address").asText(""));
        r.put("latitude", s.path("position").path("lat").asDouble());
        r.put("longitude", s.path("position").path("lng").asDouble());
        r.put("banking", s.path("banking").asBoolean());
        r.put("bike_stands", s.path("bike_stands").asInt());
        r.put("available_bikes", s.path("available_bikes").asInt());
        r.put("available_bike_stands", s.path("available_bike_stands").asInt());
        r.put("status", s.path("status").asText("OPEN"));
        r.put("last_update", s.path("last_update").asLong());
        return r;
    }

    public static void main(String[] args) throws Exception {
        boolean simulation = List.of(args).contains("--simulation");
        boolean avro = List.of(args).contains("--avro");
        int intervalle = simulation ? 10 : 60;   // l'API JCDecaux est mise à jour environ chaque minute

        String cleApi = System.getenv("JCDECAUX_API_KEY");   // jamais dans le code !
        if (!simulation && (cleApi == null || cleApi.isBlank())) {
            System.out.println("Indiquez votre clé : JCDECAUX_API_KEY=... (ou utilisez --simulation)");
            System.exit(1);
        }
        String contrat = System.getenv("JCDECAUX_CONTRACT");
        Simulation sim = simulation ? new Simulation(System.nanoTime()) : null;
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

        Properties props = Commun.configuration();
        props.put("key.serializer", StringSerializer.class.getName());
        props.put("value.serializer", StringSerializer.class.getName());
        props.put("acks", "all");
        props.put("enable.idempotence", "true");   // fiabilité (atelier 3)
        props.put("compression.type", "lz4");      // débit : des lots compressés
        props.put("linger.ms", "20");
        KafkaProducer<String, String> producer = new KafkaProducer<>(props);

        KafkaProducer<String, Object> producerAvro = null;
        Schema schema = null;
        if (avro) {
            Properties propsAvro = Commun.configuration();
            propsAvro.putAll(Map.of("key.serializer", StringSerializer.class.getName(),
                    "value.serializer", KafkaAvroSerializer.class.getName(),
                    "schema.registry.url", Commun.REGISTRY_URL, "acks", "all"));
            producerAvro = new KafkaProducer<>(propsAvro);
            schema = new Schema.Parser().parse(Commun.ressource("schemas/etat-station.avsc"));
        }
        KafkaProducer<String, Object> pa = producerAvro;
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            producer.close();
            if (pa != null) {
                pa.close();
            }
        }));

        Map<String, Long> derniers = new HashMap<>();   // on ne republie pas une station inchangée
        System.out.println("Collecte " + (simulation ? "simulée" : "JCDecaux") + " toutes les " + intervalle
                + " s -> " + Commun.STATIONS);
        while (true) {
            long debut = System.currentTimeMillis();
            List<ObjectNode> stations;
            try {
                stations = simulation ? sim.lire() : lireApi(http, cleApi, contrat);
            } catch (IOException e) {
                System.out.println("Appel à l'API impossible (" + e.getMessage() + ") : nouvel essai au prochain cycle");
                stations = List.of();
            }
            int publiees = 0;
            int invalides = 0;
            for (ObjectNode station : stations) {
                if (!station.has("number") || !station.has("contract_name")) {
                    producer.send(new ProducerRecord<>(Commun.ERREURS, null, station.toString()));
                    invalides++;
                    continue;
                }
                String cle = Commun.cle(station);
                long miseAJour = station.path("last_update").asLong();
                Long precedente = derniers.put(cle, miseAJour);
                if (precedente != null && precedente == miseAJour) {
                    continue;
                }
                producer.send(new ProducerRecord<>(Commun.STATIONS, cle, station.toString()));
                if (pa != null) {
                    pa.send(new ProducerRecord<>(Commun.STATIONS_AVRO, cle, pourAvro(schema, station)));
                }
                publiees++;
            }
            producer.flush();
            if (pa != null) {
                pa.flush();
            }
            System.out.printf("%s %d stations lues, %d publiées (changées), %d invalides%n",
                    LocalTime.now().truncatedTo(ChronoUnit.SECONDS), stations.size(), publiees, invalides);
            Thread.sleep(Math.max(intervalle * 1000L - (System.currentTimeMillis() - debut), 0));
        }
    }
}
