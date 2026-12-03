"""Fixtures communes : modèles entraînés une seule fois sur un petit jeu d'amorçage, clés RSA pour signer des jetons."""
import sys
import time
from pathlib import Path

import jwt
import pytest
from cryptography.hazmat.primitives.asymmetric import rsa

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from ia import caracteristiques, synthese  # noqa: E402
from ia.modeles import Modeles  # noqa: E402

EMETTEUR = "http://localhost:8180/realms/tukhnanutha"
AUDIENCE = "supervision-api"


@pytest.fixture(scope="session")
def jeu_amorcage():
    m, p, a = synthese.generer(nb_porteurs=16, jours=8, graine=2026)
    return caracteristiques.calculer(m, p, a)


@pytest.fixture(scope="session")
def modeles(jeu_amorcage):
    return Modeles.entrainer(jeu_amorcage, graine=2026)


@pytest.fixture(scope="session")
def cle_rsa():
    return rsa.generate_private_key(public_exponent=65537, key_size=2048)


@pytest.fixture(scope="session")
def jeton(cle_rsa):
    def fabriquer(*roles, emetteur=EMETTEUR, audience=AUDIENCE, nom="test"):
        maintenant = int(time.time())
        return jwt.encode({"iss": emetteur, "aud": audience, "sub": nom, "preferred_username": nom,
                           "iat": maintenant, "exp": maintenant + 300, "realm_access": {"roles": list(roles)}},
                          cle_rsa, algorithm="RS256")
    return fabriquer
