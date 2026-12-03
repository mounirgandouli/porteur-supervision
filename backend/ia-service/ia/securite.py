"""Jetons Keycloak (BF1), comme les services Spring : signature (JWKS), émetteur, audience « supervision-api »,
rôles métier dans realm_access.roles."""
import jwt
from fastapi import Depends, HTTPException, Request

ROLES_METIER = {"ADMIN", "OPERATEUR", "RESPONSABLE_FILIALE", "TECHNICIEN", "DIRECTION"}


class Verificateur:

    def __init__(self, issuer: str, audience: str, jwk_set_uri: str | None = None, cle_publique=None):
        """cle_publique : clé fixe (tests) ; sinon les clés sont lues sur jwk_set_uri et gardées en cache."""
        self.issuer = issuer
        self.audience = audience
        self._cle = cle_publique
        self._jwks = jwt.PyJWKClient(jwk_set_uri, cache_keys=True, lifespan=300) if jwk_set_uri else None

    def verifier(self, jeton: str) -> dict:
        cle = self._cle if self._cle is not None else self._jwks.get_signing_key_from_jwt(jeton).key
        return jwt.decode(jeton, cle, algorithms=["RS256"], audience=self.audience, issuer=self.issuer,
                          options={"require": ["exp", "iss"]})


class Utilisateur:

    def __init__(self, revendications: dict):
        self.nom = revendications.get("preferred_username") or revendications.get("sub")
        self.roles = set((revendications.get("realm_access") or {}).get("roles") or []) & ROLES_METIER

    def a_un_role(self, *roles) -> bool:
        return bool(self.roles & set(roles))


def utilisateur_courant(request: Request) -> Utilisateur:
    entete = request.headers.get("Authorization", "")
    if not entete.lower().startswith("bearer "):
        raise HTTPException(401, "Jeton absent", headers={"WWW-Authenticate": "Bearer"})
    try:
        revendications = request.app.state.verificateur.verifier(entete[7:].strip())
    except Exception:
        raise HTTPException(401, "Jeton invalide", headers={"WWW-Authenticate": "Bearer"})
    return Utilisateur(revendications)


def exiger(*roles):
    """Dépendance FastAPI : 401 sans jeton valide, 403 sans l'un des rôles."""
    def verifier(utilisateur: Utilisateur = Depends(utilisateur_courant)) -> Utilisateur:
        if not utilisateur.a_un_role(*roles):
            raise HTTPException(403, "Accès refusé")
        return utilisateur
    return verifier
