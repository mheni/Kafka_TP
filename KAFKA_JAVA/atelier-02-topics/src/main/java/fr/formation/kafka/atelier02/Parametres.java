// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier02;

/** Réglages communs aux programmes de l'atelier 2. */
final class Parametres {

    /** Points d'entrée du cluster ; modifiable avec la variable KAFKA_BOOTSTRAP. */
    static final String BOOTSTRAP = System.getenv().getOrDefault(
            "KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292");

    private Parametres() {
    }
}
