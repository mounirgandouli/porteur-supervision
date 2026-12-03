# Gestion du parc (BF2)

Page **Gestion du parc** (http://localhost:4200/parc) :

- **Ajouter** un Porteur : code unique, type A/B/C/D, position choisie **par clic sur la carte** (la ville la plus proche est proposée),
  date de mise en service prévue. Il est créé au statut **PLANIFIE** et le simulateur commence à le simuler dans les 30 s.
- **Modifier** le type et la date prévue. Le code ne change jamais. Tant que le Porteur est **PLANIFIE**, sa position
  peut aussi être corrigée (erreur de saisie, sans historique) ; une fois installé, elle ne change plus que par un déplacement.
- **Déplacer** avec un motif obligatoire ; l'historique des déplacements est affiché dans la fiche.
- **Mettre en maintenance** (avec motif et confirmation) puis **remettre en service**.
- **Retirer** (avec motif et confirmation) : archivage, la fiche et l'historique sont conservés, le Porteur disparaît de la supervision
  et sa télémétrie est rejetée. Le code reste réservé.
- **Supprimer définitivement** : seulement un Porteur **PLANIFIE qui ne s'est jamais connecté** (erreur de saisie).

Cycle de vie :

```
PLANIFIE --(premier message reçu par la Télémétrie)--> EN_SERVICE <--> EN_MAINTENANCE
    |                                                     |                 |
    +--> suppression définitive                           +-----> RETIRE <--+   (et PLANIFIE --> RETIRE)
```

## Provisionnement MQTT

Le POST de création retourne motDePasseMqtt une seule fois ; les lectures ne le retournent jamais. Le retrait révoque le compte MQTT et efface le secret chiffré ; une révocation non confirmée répond 503 et annule le retrait. Voir [Sécurité MQTT](mqtt.md).
