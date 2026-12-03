# Alertes

Le service Alertes consomme les topics `mesures`, `statuts` et `parc`. À chaque mesure, il évalue les règles actives ;
à chaque changement de statut, la règle « hors ligne ».

**Règles par défaut** (créées au premier démarrage si la table est vide, modifiables sur la page **Règles d'alerte**) :

| Règle | Condition | Sévérité |
| --- | --- | --- |
| Batterie faible | batterie < 20 % | MAJEURE |
| Batterie critique | batterie < 10 % | CRITIQUE |
| Écran éteint | écran allumé = 0 (types A, B, C seulement) | MAJEURE |
| Débit faible | débit < 5 Mbps | MINEURE |
| Porteur hors ligne | statut HORS_LIGNE | CRITIQUE |

Métriques disponibles pour de nouvelles règles : `BATTERIE_PCT`, `DEBIT_MBPS`, `CONSOMMATION_W`, `TEMPERATURE_C`,
`UTILISATEURS_WIFI`, `ECRAN_ACTIF` (1/0), `HORS_LIGNE` (1/0) ; opérateurs `INFERIEUR`, `INFERIEUR_OU_EGAL`, `SUPERIEUR`,
`SUPERIEUR_OU_EGAL`, `EGAL`, `DIFFERENT` ; sévérités `MINEURE`, `MAJEURE`, `CRITIQUE`.

**Cycle de vie d'une alerte** :

```
OUVERTE --acquitter--> ACQUITTEE --+--> RESOLUE --clôturer--> CLOTUREE
   |                               |
   +-------------------------------+   résolution automatique (retour dans les seuils, Porteur en maintenance
                                       ou retiré, règle désactivée ou supprimée) ou manuelle (POST .../resoudre)
```

- **Une seule alerte active** (OUVERTE ou ACQUITTEE) par Porteur et par règle : tant que la condition dure, l'alerte
  existante est mise à jour (dernière valeur), rien n'est rediffusé.
- **Pas d'alerte** pour un Porteur EN_MAINTENANCE ou RETIRE ; son passage en maintenance ou son retrait résout ses alertes.
- Une alerte résolue à la main alors que la condition est toujours vraie se rouvre à la mesure suivante.
- Les règles batterie < 20 % et < 10 % sont indépendantes : sous 10 %, les deux alertes sont ouvertes.

**Temps réel** : chaque nouvelle alerte et chaque changement (acquittement, résolution, clôture, sévérité) sont publiés
sur le WebSocket STOMP `/ws`, destination `/topic/alertes`, et sur le topic Kafka `alertes` (clé = code du Porteur),
au même format `{"type": "NOUVELLE" | "MISE_A_JOUR", "alerte": {...}}`. Le service Télémétrie en déduit le statut DEGRADE.

Dans l'interface : panneau **Alertes** en haut de la page Supervision (bouton « Acquitter », clic sur le code pour ouvrir
la fiche du Porteur, dont le détail liste les alertes actives comme raisons), compteur des alertes à acquitter dans
l'en-tête (rouge s'il y a une alerte critique), et une notification en haut à droite sur toutes les pages. Les alertes
reçues à moins d'une seconde d'intervalle sont **regroupées** en une seule notification (ex. « 27 nouvelles alertes
critiques », ou « 12 nouvelles alertes » avec la répartition « 3 critiques · 9 majeures »), avec un lien « Voir » ; une
rafale qui suit de près une notification la complète. Une alerte acquittée ou résolue sort de la notification.

## Batterie faible : que faire ?

- Une alerte « Batterie faible » de sévérité MAJEURE s'ouvre quand la batterie d'un Porteur passe sous 20 %.
- Sous 10 %, une seconde alerte « Batterie critique » de sévérité CRITIQUE s'ouvre en plus de la première.
- L'IA ouvre une alerte préventive de sévérité MINEURE quand l'autonomie prévue est inférieure à 3 h, ou quand le risque de panne dépasse 70 sur 100.
- Cette alerte préventive se résout quand l'autonomie prévue atteint au moins 4 h et que le risque est de 60 sur 100 ou moins.
- Un opérateur ou un administrateur peut envoyer à distance la commande « Activer le mode économie » pour ralentir la décharge.
- Dans la simulation, le mode économie limite la luminosité de l'écran à 40 % et réduit de 20 % la consommation de base.
- La commande est refusée si le Porteur est hors ligne, en maintenance ou retiré du parc.
- Un opérateur ou un administrateur crée ensuite une intervention liée à l'alerte et assigne un technicien.
- Le technicien démarre l'intervention, puis la termine avec un rapport.
- Dans la simulation, un redémarrage à distance reste sans effet si la batterie est défectueuse, et une intervention sur site est nécessaire.
- Dans la simulation, le remplacement de la batterie la remet à 80 %.
- L'acquittement ne répare pas la panne et ne résout pas l'alerte.
- Une fois l'intervention terminée, l'alerte se résout à la première mesure revenue dans les seuils, avec la mention de l'intervention.

## Porteur hors ligne : que faire ?

- Un Porteur passe hors ligne quand il n'envoie aucun message depuis 30 secondes.
- L'alerte « Porteur hors ligne » s'ouvre alors avec la sévérité CRITIQUE et concerne la filiale AEROLINK.
- Un Porteur hors ligne le reste jusqu'à son message suivant.
- Les commandes à distance sont refusées tant que le Porteur est hors ligne, car il ne les recevrait pas.
- Un opérateur ou un administrateur peut créer une intervention liée à l'alerte si le Porteur ne revient pas.
- L'alerte se résout au changement de statut qui suit le retour des messages.

## Écran éteint : que faire ?

- Une alerte « Écran éteint » de sévérité MAJEURE s'ouvre quand l'écran d'un Porteur de type A, B ou C est éteint.
- Les Porteurs de type D n'ont pas d'écran et ne sont pas concernés par cette règle.
- Cette alerte concerne la filiale TPUB.
- Un opérateur ou un administrateur peut envoyer la commande « Redémarrer l'écran ».
- Cette commande est refusée si le Porteur est hors ligne, en maintenance, retiré du parc ou de type D.
- Dans la simulation, le redémarrage de l'écran répare une panne d'écran.
- Si l'écran reste éteint, un opérateur ou un administrateur peut créer une intervention liée à l'alerte.
- L'alerte se résout à la première mesure où l'écran est de nouveau allumé.

## Règles de statut technique

Le service Télémétrie n'a plus de seuils propres : **le statut suit les règles d'alerte** (page « Règles d'alerte »).

- **HORS_LIGNE** si aucun message depuis 30 s (`supervision.delai-hors-ligne`) ; il le reste jusqu'au message suivant.
- **DEGRADE** si le Porteur a au moins une alerte **OUVERTE ou ACQUITTEE** de sévérité **MAJEURE ou CRITIQUE**,
  hors alerte « hors ligne » et hors maintenance (un Porteur en maintenance n'est jamais DEGRADE).
- Sinon **EN_SERVICE**.

Les **raisons** affichées sont les messages des alertes actives du Porteur (mineures comprises), des plus graves aux
plus anciennes. Le service Télémétrie les reçoit par le topic Kafka `alertes` et les garde dans la table `alerte_active` ;
le statut est recalculé à chaque ouverture, acquittement ou résolution d'alerte, sans attendre la mesure suivante.
Une alerte mineure seule figure dans les raisons mais laisse le Porteur EN_SERVICE.

Conséquence : modifier le seuil ou la sévérité d'une règle change aussi ce qui rend un Porteur DEGRADE. Il y a un
léger décalage (quelques millisecondes) entre une mesure hors seuil et le passage à DEGRADE, le temps que l'alerte
fasse l'aller-retour par Kafka.
