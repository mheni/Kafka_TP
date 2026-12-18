// Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
package fr.formation.kafka.atelier10;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.ScramCredentialInfo;
import org.apache.kafka.clients.admin.ScramMechanism;
import org.apache.kafka.clients.admin.UserScramCredentialUpsertion;
import org.apache.kafka.clients.admin.UserScramCredentialsDescription;
import org.apache.kafka.common.acl.AccessControlEntry;
import org.apache.kafka.common.acl.AclBinding;
import org.apache.kafka.common.acl.AclBindingFilter;
import org.apache.kafka.common.acl.AclOperation;
import org.apache.kafka.common.acl.AclPermissionType;
import org.apache.kafka.common.resource.PatternType;
import org.apache.kafka.common.resource.ResourcePattern;
import org.apache.kafka.common.resource.ResourceType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * Atelier 10 - Partie B.4 : gérer utilisateurs et ACL par programme (à lancer en tant qu'admin).
 *
 * <pre>
 *   (sans argument)                                  liste les utilisateurs SCRAM et les ACL
 *   creer-lecteur &lt;utilisateur&gt; &lt;mot de passe&gt; &lt;topic&gt;   crée un compte en lecture seule sur un topic
 * </pre>
 */
public final class AdminSecurise {

    public static void main(String[] args) throws Exception {
        try (Admin admin = Admin.create(Parametres.securite())) {
            if (args.length >= 4 && args[0].equals("creer-lecteur")) {
                creerLecteur(admin, args[1], args[2], args[3]);
            }
            afficher(admin);
        } catch (ExecutionException e) {
            System.out.println("Refusé : " + Parametres.expliquer(e.getCause()));
        }
    }

    private static void afficher(Admin admin) throws Exception {
        // Les utilisateurs SCRAM : le cluster ne stocke qu'une empreinte salée du mot de passe
        System.out.println("Utilisateurs SCRAM :");
        Map<String, UserScramCredentialsDescription> utilisateurs =
                admin.describeUserScramCredentials().all().get();
        utilisateurs.forEach((nom, description) -> description.credentialInfos().forEach(info ->
                System.out.printf("  %-10s %s, %d itérations%n", nom, info.mechanism(), info.iterations())));

        // Toutes les ACL
        System.out.println("\nACL :");
        for (AclBinding acl : admin.describeAcls(AclBindingFilter.ANY).values().get()) {
            System.out.printf("  %-6s %-12s %-10s sur %s %s (%s), depuis %s%n",
                    acl.entry().permissionType(), acl.entry().principal(), acl.entry().operation(),
                    acl.pattern().resourceType(), acl.pattern().name(), acl.pattern().patternType(),
                    acl.entry().host());
        }
    }

    /** Crée un compte SCRAM, avec le droit de lire un topic dans un groupe "<utilisateur>-*". */
    private static void creerLecteur(Admin admin, String utilisateur, String mdp, String topic) throws Exception {
        // 1. Le compte : mécanisme SCRAM-SHA-512, 8192 itérations du hachage
        admin.alterUserScramCredentials(List.of(new UserScramCredentialUpsertion(utilisateur,
                new ScramCredentialInfo(ScramMechanism.SCRAM_SHA_512, 8192), mdp))).all().get();
        System.out.println("Compte " + utilisateur + " créé");

        // 2. Les ACL du principe du moindre privilège : lire ce topic, et rien d'autre
        String principal = "User:" + utilisateur;
        List<AclBinding> acls = new ArrayList<>();
        ResourcePattern leTopic = new ResourcePattern(ResourceType.TOPIC, topic, PatternType.LITERAL);
        acls.add(new AclBinding(leTopic, new AccessControlEntry(principal, "*", AclOperation.READ, AclPermissionType.ALLOW)));
        acls.add(new AclBinding(leTopic, new AccessControlEntry(principal, "*", AclOperation.DESCRIBE, AclPermissionType.ALLOW)));
        // Les groupes dont le nom commence par "<utilisateur>-" (motif PREFIXED)
        ResourcePattern sesGroupes = new ResourcePattern(ResourceType.GROUP, utilisateur + "-", PatternType.PREFIXED);
        acls.add(new AclBinding(sesGroupes, new AccessControlEntry(principal, "*", AclOperation.READ, AclPermissionType.ALLOW)));
        admin.createAcls(acls).all().get();
        System.out.println("ACL créées : lecture de " + topic + ", groupes " + utilisateur + "-*\n");
    }
}
