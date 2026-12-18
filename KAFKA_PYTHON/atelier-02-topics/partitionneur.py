# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Le calcul du partitionneur par défaut de Kafka (côté Java) pour une clé non nulle :

    partition = toPositive(murmur2(octets de la clé)) % nombre de partitions

Ce module reproduit l'algorithme murmur2 de la bibliothèque Java de Kafka
(org.apache.kafka.common.utils.Utils.murmur2), octet pour octet.
"""


def murmur2(donnees: bytes) -> int:
    """Empreinte murmur2 (graine 0x9747b28c) renvoyée comme un entier signé 32 bits."""
    longueur = len(donnees)
    m = 0x5BD1E995
    r = 24
    h = (0x9747B28C ^ longueur) & 0xFFFFFFFF

    # Traitement des octets par blocs de 4
    for i in range(longueur // 4):
        j = i * 4
        k = (donnees[j] | (donnees[j + 1] << 8)
             | (donnees[j + 2] << 16) | (donnees[j + 3] << 24))
        k = (k * m) & 0xFFFFFFFF
        k ^= k >> r
        k = (k * m) & 0xFFFFFFFF
        h = (h * m) & 0xFFFFFFFF
        h ^= k

    # Les 1 à 3 octets restants
    reste = longueur % 4
    debut = longueur - reste
    if reste == 3:
        h ^= donnees[debut + 2] << 16
    if reste >= 2:
        h ^= donnees[debut + 1] << 8
    if reste >= 1:
        h ^= donnees[debut]
        h = (h * m) & 0xFFFFFFFF

    h ^= h >> 13
    h = (h * m) & 0xFFFFFFFF
    h ^= h >> 15
    # Conversion en entier signé, comme un int Java
    return h - (1 << 32) if h & 0x80000000 else h


def partition_attendue(cle: str, nb_partitions: int) -> int:
    """La partition que choisira le partitionneur Java (et murmur2_random) pour cette clé."""
    empreinte = murmur2(cle.encode("utf-8"))
    return (empreinte & 0x7FFFFFFF) % nb_partitions      # toPositive, puis modulo
