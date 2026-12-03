"""Génère l'autorité de certification (CA) du projet et le certificat serveur de Mosquitto (TLS, port 8883).

Usage, depuis la racine du dépôt :
    pip install cryptography        # une seule fois
    python infra/mosquitto/generer-certificats.py            # crée infra/mosquitto/certs/
    python infra/mosquitto/generer-certificats.py --renouveler   # refait le certificat serveur (même CA)

Fichiers produits (infra/mosquitto/certs/, ignoré par Git) :
    ca.crt         certificat public de la CA : à donner à tous les clients MQTT (variable MQTT_CA_FICHIER)
    ca.key         clé privée de la CA : à garder hors des conteneurs
    serveur.crt    certificat du broker (noms valides : mosquitto, ps-mosquitto, localhost, 127.0.0.1)
    serveur.key    clé privée du broker

Certificats AUTO-SIGNÉS destinés à la démonstration et au développement : ils prouvent le chiffrement et l'authenticité
du broker pour les clients du projet, mais ne remplacent pas une PKI de production.
"""
import datetime
import ipaddress
import os
import sys
from pathlib import Path

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import ExtendedKeyUsageOID, NameOID

DOSSIER = Path(__file__).parent / "certs"
NOMS_DNS = ["mosquitto", "ps-mosquitto", "localhost"]
ADRESSES_IP = ["127.0.0.1"]


def _cle():
    return ec.generate_private_key(ec.SECP256R1())


def _nom(cn):
    return x509.Name([x509.NameAttribute(NameOID.ORGANIZATION_NAME, "Tukhnanutha - Supervision des Porteurs"),
                      x509.NameAttribute(NameOID.COMMON_NAME, cn)])


def _ecrire_cle(chemin, cle):
    chemin.write_bytes(cle.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8,
                                         serialization.NoEncryption()))
    try:
        chemin.chmod(0o644 if chemin.name == "serveur.key" else 0o600)  # lisible par le conteneur mosquitto
    except OSError:
        pass


def generer(renouveler=False):
    DOSSIER.mkdir(parents=True, exist_ok=True)
    maintenant = datetime.datetime.now(datetime.timezone.utc) - datetime.timedelta(minutes=5)
    ca_crt, ca_key = DOSSIER / "ca.crt", DOSSIER / "ca.key"
    if ca_crt.exists() and ca_key.exists():
        ca = x509.load_pem_x509_certificate(ca_crt.read_bytes())
        cle_ca = serialization.load_pem_private_key(ca_key.read_bytes(), None)
        if not renouveler and (DOSSIER / "serveur.crt").exists():
            print("Certificats déjà présents dans", DOSSIER, "(--renouveler pour refaire le certificat serveur).")
            return
    else:
        cle_ca = _cle()
        sujet = _nom("CA Supervision Porteurs (démonstration)")
        ca = (x509.CertificateBuilder().subject_name(sujet).issuer_name(sujet).public_key(cle_ca.public_key())
              .serial_number(x509.random_serial_number()).not_valid_before(maintenant)
              .not_valid_after(maintenant + datetime.timedelta(days=1825))
              .add_extension(x509.BasicConstraints(ca=True, path_length=0), critical=True)
              .add_extension(x509.KeyUsage(digital_signature=True, key_cert_sign=True, crl_sign=True,
                                           content_commitment=False, key_encipherment=False, data_encipherment=False,
                                           key_agreement=False, encipher_only=False, decipher_only=False), critical=True)
              .sign(cle_ca, hashes.SHA256()))
        ca_crt.write_bytes(ca.public_bytes(serialization.Encoding.PEM))
        _ecrire_cle(ca_key, cle_ca)
    cle_srv = _cle()
    alt = [x509.DNSName(n) for n in NOMS_DNS] + [x509.IPAddress(ipaddress.ip_address(a)) for a in ADRESSES_IP]
    srv = (x509.CertificateBuilder().subject_name(_nom("mosquitto")).issuer_name(ca.subject)
           .public_key(cle_srv.public_key()).serial_number(x509.random_serial_number())
           .not_valid_before(maintenant).not_valid_after(maintenant + datetime.timedelta(days=730))
           .add_extension(x509.SubjectAlternativeName(alt), critical=False)
           .add_extension(x509.BasicConstraints(ca=False, path_length=None), critical=True)
           .add_extension(x509.ExtendedKeyUsage([ExtendedKeyUsageOID.SERVER_AUTH]), critical=False)
           .sign(cle_ca, hashes.SHA256()))
    (DOSSIER / "serveur.crt").write_bytes(srv.public_bytes(serialization.Encoding.PEM))
    _ecrire_cle(DOSSIER / "serveur.key", cle_srv)
    print("Certificats générés dans", DOSSIER)
    print("Clients : MQTT_CA_FICHIER=" + str(ca_crt.resolve()) + " et MQTT_BROKER_URL=ssl://<hôte>:8883")


if __name__ == "__main__":
    generer("--renouveler" in sys.argv)
