# Commandes à distance (BF6)

Depuis le panneau de détail d'un Porteur (section **Commandes**, ADMIN et OPERATEUR), avec confirmation avant envoi :

| Commande | Paramètre | Effet (simulateur) |
| --- | --- | --- |
| `REDEMARRER_COEUR` | `coeur` : `ECRAN`, `ROUTEUR` ou `CAPTEURS` | Redémarrage en ~3 s. `ECRAN` répare une panne d'écran ; `ROUTEUR` coupe les sessions Wi-Fi |
| `MODE_ECONOMIE` | `actif` : `true` / `false` | Écran à 40 % de luminosité et consommation de base −20 % ; badge « Mode économie » |
| `CHANGER_CONTENU_ECRAN` | `contenuId` (1 à 64 caractères `[A-Za-z0-9._-]`) | Champ `contenuEcran` de la télémétrie mis à jour. **Pas pour un type D** |

**Cycle de vie** : `EN_ATTENTE` (enregistrée) → `ENVOYEE` (publiée en MQTT, QoS 1) → `ACCUSEE` (le Porteur l'a reçue)
→ `EXECUTEE` ou `ECHOUEE` (résultat du Porteur, avec un message). `EXPIREE` si aucun accusé sous **30 s** après l'envoi
(ou aucun résultat 2 min après l'accusé). Si le broker MQTT est injoignable, la commande est `ECHOUEE` tout de suite.
Une commande terminée ne change plus : un accusé tardif est ignoré. Le simulateur fait échouer ~5 % des commandes au
hasard (`SIMULATEUR_PROBABILITE_ECHEC_COMMANDE`, 0 pour une démo sans échec), et ne répond pas pendant une panne réseau.

**Refus** (409, rien n'est envoyé) : Porteur retiré, en maintenance ou hors ligne, inconnu ou sans télémétrie, ou commande
d'écran (`CHANGER_CONTENU_ECRAN`, `REDEMARRER_COEUR` `ECRAN`) pour un type D. L'état est lu sur le service Télémétrie
(`GET /api/porteurs/{code}`) avec le jeton de l'utilisateur. Paramètres incorrects : 400.

```
POST /api/commandes  {"porteurCode": "TN-SOU-001", "type": "REDEMARRER_COEUR", "parametres": {"coeur": "ECRAN"}}
  → MQTT porteurs/TN-SOU-001/commandes        {"commandeId": 42, "type": "REDEMARRER_COEUR", "parametres": {"coeur": "ECRAN"}, "horodatage": "..."}
  ← MQTT porteurs/TN-SOU-001/commandes/ack    {"commandeId": 42, "statut": "ACCUSEE", "message": "Commande reçue", "horodatage": "..."}
  ← MQTT porteurs/TN-SOU-001/commandes/ack    {"commandeId": 42, "statut": "EXECUTEE", "message": "Écran redémarré : panne réparée", ...}
```

| Méthode | URL (via la gateway) | Rôles | Effet |
| --- | --- | --- | --- |
| POST | `/api/commandes` | ADMIN, OPERATEUR | Envoi → 201 avec la commande (`ENVOYEE`, ou `ECHOUEE` si MQTT est injoignable) |
| GET | `/api/commandes?porteur=CODE&limite=20` | tous | Historique, les plus récentes d'abord (sans `porteur` : tout le parc ; limite ≤ 100) |
| GET | `/api/commandes/{id}` | tous | Une commande |
| WebSocket | `/ws/commandes` (STOMP, `?access_token=`) | tous | S'abonner à `/topic/commandes` : chaque changement de statut |

Chaque changement de statut part aussi sur le topic Kafka `commandes` (clé = code du Porteur, valeur = la commande
complète). Historique dans le schéma `commandes` de la base `supervision`. Le panneau suit le statut en temps réel,
affiche les 8 dernières commandes du Porteur et n'autorise qu'une commande à la fois par Porteur.

**Démonstration** : sur un Porteur avec écran, « Panne écran » (section Démo) → alerte « Écran éteint », Porteur
DEGRADE ; puis Commandes → « Redémarrer l'écran » → Confirmer : Envoyée, Reçue, Exécutée en ~3 s, l'écran se rallume au
message suivant, l'alerte se résout et le Porteur repasse En service.
