#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 10 - Partie B.4 : gérer utilisateurs et ACL par programme (à lancer en tant qu'admin).

    KAFKA_USER=admin KAFKA_PASSWORD=admin-secret python admin_securise.py
    KAFKA_USER=admin KAFKA_PASSWORD=admin-secret python admin_securise.py creer-lecteur <utilisateur> <mot de passe> <topic>
"""
import sys

from confluent_kafka import KafkaException
from confluent_kafka.admin import (
    AclBinding,
    AclBindingFilter,
    AclOperation,
    AclPermissionType,
    AdminClient,
    ResourcePatternType,
    ResourceType,
    ScramCredentialInfo,
    ScramMechanism,
    UserScramCredentialUpsertion,
)

from securite import config_securite


def afficher(admin):
    # Les utilisateurs SCRAM : le cluster ne stocke qu'une empreinte salée du mot de passe
    print("Utilisateurs SCRAM :")
    for nom, description in admin.describe_user_scram_credentials().result().items():
        for info in description.scram_credential_infos:
            print(f"  {nom:<10} {info.mechanism.name}, {info.iterations} itérations")

    # Toutes les ACL : un filtre qui accepte tout
    filtre = AclBindingFilter(ResourceType.ANY, None, ResourcePatternType.ANY,
                              None, None, AclOperation.ANY, AclPermissionType.ANY)
    print("\nACL :")
    for acl in admin.describe_acls(filtre).result():
        print(f"  {acl.permission_type.name:<6} {acl.principal:<12} {acl.operation.name:<10} sur "
              f"{acl.restype.name} {acl.name} ({acl.resource_pattern_type.name}), depuis {acl.host}")


def creer_lecteur(admin, utilisateur, mdp, topic):
    """Crée un compte SCRAM, avec le droit de lire un topic dans un groupe "<utilisateur>-*"."""
    # 1. Le compte : mécanisme SCRAM-SHA-512, 8192 itérations du hachage
    info = ScramCredentialInfo(ScramMechanism.SCRAM_SHA_512, 8192)
    for f in admin.alter_user_scram_credentials(
            [UserScramCredentialUpsertion(utilisateur, info, mdp.encode())]).values():
        f.result()
    print(f"Compte {utilisateur} créé")

    # 2. Les ACL du principe du moindre privilège : lire ce topic, et rien d'autre
    principal = f"User:{utilisateur}"
    acls = [
        AclBinding(ResourceType.TOPIC, topic, ResourcePatternType.LITERAL,
                   principal, "*", AclOperation.READ, AclPermissionType.ALLOW),
        AclBinding(ResourceType.TOPIC, topic, ResourcePatternType.LITERAL,
                   principal, "*", AclOperation.DESCRIBE, AclPermissionType.ALLOW),
        # Les groupes dont le nom commence par "<utilisateur>-" (motif PREFIXED)
        AclBinding(ResourceType.GROUP, f"{utilisateur}-", ResourcePatternType.PREFIXED,
                   principal, "*", AclOperation.READ, AclPermissionType.ALLOW),
    ]
    for f in admin.create_acls(acls).values():
        f.result()
    print(f"ACL créées : lecture de {topic}, groupes {utilisateur}-*\n")


def main():
    admin = AdminClient(config_securite())
    try:
        if len(sys.argv) >= 5 and sys.argv[1] == "creer-lecteur":
            creer_lecteur(admin, sys.argv[2], sys.argv[3], sys.argv[4])
        afficher(admin)
    except KafkaException as e:
        print(f"Refusé : {e.args[0].str()}")
        sys.exit(1)


if __name__ == "__main__":
    main()
