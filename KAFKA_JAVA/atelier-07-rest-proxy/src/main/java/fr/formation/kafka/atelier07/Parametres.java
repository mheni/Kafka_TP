// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier07;

/** Paramètres communs de l'atelier 7 (modifiables par variables d'environnement). */
public final class Parametres {

    /** Adresse de REST Proxy. */
    public static final String REST_URL = env("REST_URL", "http://localhost:8082");

    /** Topic utilisé par le producer et le consumer. */
    public static final String TOPIC = env("TOPIC", "commandes-rest");

    /** Groupe des consumers REST de la version Java. */
    public static final String GROUPE = "rest-groupe-java";

    private Parametres() { }

    private static String env(String nom, String defaut) {
        String valeur = System.getenv(nom);
        return valeur == null || valeur.isBlank() ? defaut : valeur;
    }
}
