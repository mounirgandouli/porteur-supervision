"""
Génère realm-tukhnanutha.json, importé par Keycloak au démarrage (docker compose, --import-realm).

Le fichier JSON est versionné : ce script sert seulement à le régénérer proprement après une modification
(la configuration du profil utilisateur est un JSON encodé dans une chaîne, pénible à éditer à la main).
Usage : python infra/keycloak/generer-realm.py
"""
import json
from pathlib import Path

FILIALES = ["TPUB", "AEROLINK", "ANEO", "SPH_AIR", "AXGEN", "TPOT", "TDC"]
ROLES = {
    "ADMIN": "Tout : parc, règles d'alerte, utilisateurs",
    "OPERATEUR": "Supervision, alertes (acquitter, résoudre), pannes de démonstration ; parc en lecture",
    "RESPONSABLE_FILIALE": "Lecture seule ; ne voit que les alertes liées à sa filiale",
    "TECHNICIEN": "Lecture de la supervision",
    "DIRECTION": "Tableaux de bord et statistiques en lecture seule",
    "IDENTIFIANTS_MQTT": "Accès interne aux identifiants MQTT, compte de service uniquement",
    "SIMULATEUR": "Rôle technique du compte de service du simulateur (lecture du parc, jeu de données initial)",
    "DIFFUSION_CAMPAGNES": "Rôle technique du compte de service Campagnes : changer le contenu d'un écran et lire l'état d'un Porteur",
    "DESTINATAIRES_NOTIFICATION": "Accès interne aux adresses e-mail des destinataires d'escalade, compte de service Incidents uniquement",
}
FRONTEND = "http://localhost:4200"
AUDIENCE = "supervision-api"
SECRET_SIMULATEUR = "${SIMULATEUR_CLIENT_SECRET}"
SECRET_GESTION_UTILISATEURS = "${GESTION_UTILISATEURS_CLIENT_SECRET}"
SECRET_INCIDENTS = "${INCIDENTS_CLIENT_SECRET}"
SECRET_CAMPAGNES = "${CAMPAGNES_CLIENT_SECRET}"
# Droits du compte de service du service Utilisateurs : les utilisateurs et la lecture des rôles, rien d'autre
# (ni manage-realm, ni manage-clients : il ne peut pas modifier la configuration du realm).
DROITS_GESTION_UTILISATEURS = ["manage-users", "view-users", "query-users", "view-realm"]

# Profil utilisateur déclaratif (Keycloak 24+) : attributs par défaut + « filiale », modifiable par l'admin seulement.
PERMISSIONS = {"view": ["admin", "user"], "edit": ["admin", "user"]}
profil = {
    "attributes": [
        {"name": "username", "displayName": "${username}", "multivalued": False, "permissions": PERMISSIONS,
         "validations": {"length": {"min": 3, "max": 255}, "username-prohibited-characters": {},
                         "up-username-not-idn-homograph": {}}},
        {"name": "email", "displayName": "${email}", "multivalued": False, "permissions": PERMISSIONS,
         "required": {"roles": ["user"]}, "validations": {"email": {}, "length": {"max": 255}}},
        {"name": "firstName", "displayName": "${firstName}", "multivalued": False, "permissions": PERMISSIONS,
         "required": {"roles": ["user"]},
         "validations": {"length": {"max": 255}, "person-name-prohibited-characters": {}}},
        {"name": "lastName", "displayName": "${lastName}", "multivalued": False, "permissions": PERMISSIONS,
         "required": {"roles": ["user"]},
         "validations": {"length": {"max": 255}, "person-name-prohibited-characters": {}}},
        {"name": "filiale", "displayName": "Filiale", "multivalued": False,
         "permissions": {"view": ["admin", "user"], "edit": ["admin"]},
         "validations": {"options": {"options": FILIALES}},
         "annotations": {"inputType": "select"}},
    ],
    "groups": [{"name": "user-metadata", "displayHeader": "User metadata",
                "displayDescription": "Attributes, which refer to user metadata"}],
}


def mapper_audience(nom):
    return {"name": "audience " + AUDIENCE, "protocol": "openid-connect", "protocolMapper": "oidc-audience-mapper",
            "config": {"included.custom.audience": AUDIENCE, "access.token.claim": "true",
                       "id.token.claim": "false", "introspection.token.claim": "true"}}


def utilisateur(login, prenom, nom, role, filiale=None):
    u = {
        "username": login, "enabled": True, "firstName": prenom, "lastName": nom,
        "email": f"{login}@demo.tukhnanutha.tn", "emailVerified": True,
        "credentials": [{"type": "password", "value": "demo", "temporary": False}],
        "realmRoles": [role, "default-roles-tukhnanutha"],
    }
    if filiale:
        u["attributes"] = {"filiale": [filiale]}
    if role == "ADMIN":
        # gestion des utilisateurs du realm depuis la console d'administration Keycloak
        u["clientRoles"] = {"realm-management": ["manage-users", "view-users", "query-users", "query-groups",
                                                  "view-realm"]}
    return u


realm = {
    "realm": "tukhnanutha",
    "displayName": "Tukhnanutha — Supervision des Porteurs",
    "enabled": True,
    "sslRequired": "external",
    "registrationAllowed": False,
    "loginWithEmailAllowed": False,
    "internationalizationEnabled": True,
    "supportedLocales": ["fr", "en"],
    "defaultLocale": "fr",
    "accessTokenLifespan": 300,
    "ssoSessionIdleTimeout": 3600,
    "roles": {"realm": [{"name": r, "description": d} for r, d in ROLES.items()]},
    "components": {
        "org.keycloak.userprofile.UserProfileProvider": [{
            "providerId": "declarative-user-profile", "subComponents": {},
            "config": {"kc.user.profile.config": [json.dumps(profil, ensure_ascii=False)]},
        }]
    },
    "clients": [
        {
            "clientId": "supervision-frontend",
            "name": "Frontend Angular de supervision",
            "enabled": True,
            "publicClient": True,
            "standardFlowEnabled": True,
            "directAccessGrantsEnabled": False,
            "implicitFlowEnabled": False,
            "redirectUris": [FRONTEND + "/*"],
            "webOrigins": [FRONTEND],
            "attributes": {"pkce.code.challenge.method": "S256", "post.logout.redirect.uris": FRONTEND + "/*"},
            "protocolMappers": [
                mapper_audience("frontend"),
                {"name": "filiale", "protocol": "openid-connect", "protocolMapper": "oidc-usermodel-attribute-mapper",
                 "config": {"user.attribute": "filiale", "claim.name": "filiale", "jsonType.label": "String",
                            "access.token.claim": "true", "id.token.claim": "true", "userinfo.token.claim": "true",
                            "introspection.token.claim": "true", "multivalued": "false"}},
            ],
        },
        {
            "clientId": "simulateur",
            "name": "Simulateur (compte de service)",
            "enabled": True,
            "publicClient": False,
            "secret": SECRET_SIMULATEUR,
            "clientAuthenticatorType": "client-secret",
            "serviceAccountsEnabled": True,
            "standardFlowEnabled": False,
            "directAccessGrantsEnabled": False,
            "protocolMappers": [mapper_audience("simulateur")],
        },
        {
            "clientId": "gestion-utilisateurs",
            "name": "Service Utilisateurs (compte de service, API d'administration)",
            "enabled": True,
            "publicClient": False,
            "secret": SECRET_GESTION_UTILISATEURS,
            "clientAuthenticatorType": "client-secret",
            "serviceAccountsEnabled": True,
            "standardFlowEnabled": False,
            "directAccessGrantsEnabled": False,
        },
        {
            "clientId": "incident-service",
            "name": "Service Incidents (compte de service, lecture des destinataires d'escalade)",
            "enabled": True,
            "publicClient": False,
            "secret": SECRET_INCIDENTS,
            "clientAuthenticatorType": "client-secret",
            "serviceAccountsEnabled": True,
            "standardFlowEnabled": False,
            "directAccessGrantsEnabled": False,
            "protocolMappers": [mapper_audience("incident-service")],
        },
        {
            "clientId": "campagne-service",
            "name": "Service Campagnes (compte de service, changement de contenu des écrans)",
            "enabled": True,
            "publicClient": False,
            "secret": SECRET_CAMPAGNES,
            "clientAuthenticatorType": "client-secret",
            "serviceAccountsEnabled": True,
            "standardFlowEnabled": False,
            "directAccessGrantsEnabled": False,
            "protocolMappers": [mapper_audience("campagne-service")],
        },
    ],
    "users": [
        utilisateur("admin", "Amira", "Administratrice", "ADMIN"),
        utilisateur("operateur", "Omar", "Opérateur", "OPERATEUR"),
        utilisateur("resp.tpub", "Rania", "Responsable TPUB", "RESPONSABLE_FILIALE", "TPUB"),
        utilisateur("resp.aerolink", "Rami", "Responsable AEROLINK", "RESPONSABLE_FILIALE", "AEROLINK"),
        utilisateur("resp.sphair", "Sami", "Responsable SPH_AIR", "RESPONSABLE_FILIALE", "SPH_AIR"),
        utilisateur("resp.axgen", "Aya", "Responsable AXGEN", "RESPONSABLE_FILIALE", "AXGEN"),
        utilisateur("resp.aneo", "Anis", "Responsable ANEO", "RESPONSABLE_FILIALE", "ANEO"),
        utilisateur("resp.tdc", "Tasnim", "Responsable TDC", "RESPONSABLE_FILIALE", "TDC"),
        utilisateur("resp.tpot", "Talel", "Responsable TPOT", "RESPONSABLE_FILIALE", "TPOT"),
        utilisateur("technicien", "Tarek", "Technicien", "TECHNICIEN"),
        utilisateur("direction", "Dalila", "Direction", "DIRECTION"),
        {"username": "service-account-simulateur", "enabled": True, "serviceAccountClientId": "simulateur",
         "realmRoles": ["SIMULATEUR", "IDENTIFIANTS_MQTT", "default-roles-tukhnanutha"]},
        {"username": "service-account-incident-service", "enabled": True, "serviceAccountClientId": "incident-service",
         "realmRoles": ["DESTINATAIRES_NOTIFICATION", "default-roles-tukhnanutha"]},
        {"username": "service-account-campagne-service", "enabled": True, "serviceAccountClientId": "campagne-service",
         "realmRoles": ["DIFFUSION_CAMPAGNES", "default-roles-tukhnanutha"]},
        {"username": "service-account-gestion-utilisateurs", "enabled": True,
         "serviceAccountClientId": "gestion-utilisateurs", "realmRoles": ["default-roles-tukhnanutha"],
         "clientRoles": {"realm-management": DROITS_GESTION_UTILISATEURS}},
    ],
}

sortie = Path(__file__).with_name("realm-tukhnanutha.json")
sortie.write_text(json.dumps(realm, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
print(f"{sortie} écrit ({len(realm['users'])} utilisateurs, {len(realm['clients'])} clients)")
