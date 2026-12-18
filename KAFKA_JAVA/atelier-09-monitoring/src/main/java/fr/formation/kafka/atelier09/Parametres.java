// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier09;

/** Paramètres communs de l'atelier 9 (modifiables par variables d'environnement). */
public final class Parametres {

    public static final String BOOTSTRAP = env("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292");

    /** Port HTTP de l'exporteur de lag (le même que kafka_exporter). */
    public static final int PORT = Integer.parseInt(env("PORT", "9308"));

    /** Topic alimenté par scripts/07_generer_charge.sh. */
    public static final String TOPIC = "monitoring-demo";

    private Parametres() { }

    static String env(String nom, String defaut) {
        String valeur = System.getenv(nom);
        return valeur == null || valeur.isBlank() ? defaut : valeur;
    }
}
