# Interventions (BF7)

Une intervention envoie un technicien sur site, pour ce qu'aucune commande à distance ne peut régler. Elle peut être
**corrective** (problème déjà détecté) ou **préventive** (contrôle planifié, indépendant d'une panne ou d'une prédiction IA).

**Cycle de vie** : `PLANIFIEE` → `EN_COURS` (le technicien assigné la **démarre**) → `TERMINEE` (il la **termine avec un
rapport obligatoire**, 10 caractères au moins) ; `ANNULEE` depuis PLANIFIEE ou EN_COURS (motif facultatif). Le technicien
s'assigne ou se réassigne tant que l'intervention n'a pas démarré. Priorités : BASSE, NORMALE, HAUTE, URGENTE.

**Création** (ADMIN, OPERATEUR), formulaire de la page **Interventions**, ouvert pré-rempli depuis :
- une alerte (panneau des alertes, « Créer une intervention ») : Porteur, alerte, message, priorité selon la sévérité ;
- une commande ECHOUEE ou EXPIREE (section Commandes du panneau détail) : Porteur, commande tentée et son message d'erreur ;
- la fiche d'un Porteur (section Interventions du panneau détail, qui montre aussi son historique).

Pour un contrôle préventif, l'opérateur choisit une date, un technicien éventuel et au moins un domaine : énergie,
réseau, écran ou capteurs météo. Les contrôles d'écran sont refusés pour un Porteur de type D. Un contrôle préventif
ne peut pas être lié à une alerte ou une commande corrective. À la clôture, le technicien choisit pour chaque domaine
« Conforme », « À surveiller » ou « Réparation nécessaire », puis saisit son rapport. Les résultats figurent dans
l'historique de l'intervention et restent filtrés selon le périmètre actuel des rôles. Une réparation nécessaire
peut ensuite donner lieu à une intervention corrective distincte.

Le service refuse (409) un Porteur inconnu ou RETIRE (registre tenu à jour par le topic Kafka `parc` ; un Porteur absent
du topic, par exemple créé avant le volume Kafka, est demandé au service Parc, qui fait foi), une alerte ou une
commande d'un autre Porteur, un technicien qui n'a pas le rôle TECHNICIEN ou dont le compte est désactivé, une date passée.
Les techniciens viennent de Keycloak (service Utilisateurs, `GET /api/utilisateurs/techniciens`). Le retrait d'un Porteur
annule ses interventions ouvertes.

**Fin d'une intervention** (topic Kafka `interventions`) :
- le **simulateur** répare le Porteur (après une panne batterie : module remplacé, charge à 80 %) ;
- le **service Alertes** note l'intervention sur l'alerte liée, qui passe RESOLUE à la mesure suivante si le problème a
  disparu (« Retour dans les seuils (80 %) après l'intervention #N ») ; si le problème persiste, elle reste ouverte.

**Qui voit quoi** : ADMIN, OPERATEUR et DIRECTION voient toutes les interventions ; un TECHNICIEN seulement les siennes
(page d'accueil « Mes interventions », avec Démarrer et Terminer) ; un RESPONSABLE_FILIALE seulement celles liées à une
alerte de sa filiale (batterie → SPH_AIR et AXGEN, écran → TPUB, débit et hors ligne → AEROLINK), comme les alertes.

| Méthode | URL (via la gateway) | Rôles | Effet |
| --- | --- | --- | --- |
| GET | `/api/interventions?statut=&technicien=&priorite=&porteur=&datePrevue=` | tous (dans leur périmètre) | Liste, les plus récentes d'abord ; `datePrevue=AAAA-MM-JJ` lit tout le jour demandé, sans le plafond des 500 plus récentes (planificateur) |
| GET | `/api/interventions/{id}` | tous (dans leur périmètre, sinon 404) | Une intervention |
| POST | `/api/interventions` | ADMIN, OPERATEUR | Création (`porteurCode`, `alerteId`?, `commandeId`?, `titre`, `description`?, `priorite`, `technicien`?, `datePrevue`, `nature`? = `CORRECTIVE`, `domainesControle`? = `[]`) |
| PUT | `/api/interventions/{id}/technicien` | ADMIN, OPERATEUR | Assignation `{"technicien": "technicien"}` |
| POST | `/api/interventions/{id}/annuler` | ADMIN, OPERATEUR | Annulation `{"motif": "..."}` |
| POST | `/api/interventions/{id}/demarrer` | TECHNICIEN assigné | Démarrage |
| POST | `/api/interventions/{id}/terminer` | TECHNICIEN assigné | Fin corrective `{"rapport": "..."}` ; contrôle préventif : ajouter `resultatsControle` (une valeur par domaine sélectionné) |

Nature et domaines : `nature` vaut `CORRECTIVE` ou `PREVENTIVE` ; `domainesControle` contient les valeurs `ENERGIE`,
`RESEAU`, `ECRAN`, `METEO`. Résultats : `CONFORME`, `A_SURVEILLER`, `REPARATION_NECESSAIRE`. Les anciens messages et
interventions sans champ `nature` restent interprétés comme correctifs. Le simulateur ne répare automatiquement que
les interventions correctives terminées.

Exemple de création d'un contrôle préventif :

```json
{
  "porteurCode": "TN-SOU-001",
  "titre": "Contrôle préventif réseau et météo",
  "priorite": "NORMALE",
  "datePrevue": "2026-11-05",
  "nature": "PREVENTIVE",
  "domainesControle": ["RESEAU", "METEO"]
}
```

Exemple de clôture par le technicien :

```json
{
  "rapport": "Débit vérifié, connexion stable sur site.",
  "resultatsControle": {
    "RESEAU": "CONFORME",
    "METEO": "A_SURVEILLER"
  }
}
```

**Démonstration complète** : Démo « Panne batterie » sur un Porteur → alerte « Batterie faible », DEGRADE ; Commandes →
« Redémarrer le routeur » → ECHOUEE « Redémarrage sans effet : batterie défectueuse… » ; « Créer une intervention » sous la
commande → assigner à `technicien` → se connecter en `technicien` : Mes interventions → Démarrer → Terminer avec un rapport
→ batterie à 80 %, alerte résolue, Porteur En service.
# Suivi des équipements à partir des contrôles préventifs

La liste Interventions regroupe les résultats préventifs par équipement logique (`Porteur + domaine`). Les résultats
`A_SURVEILLER` et `REPARATION_NECESSAIRE` alimentent l'historique ; `CONFORME` n'ajoute pas de signalement. À partir
de trois signalements, ou de deux réparations nécessaires, l'interface recommande de planifier le remplacement.
L'historique expose aussi les interventions et rapports qui justifient la recommandation. Il est calculé à partir des
500 interventions les plus récentes, conformément à la limite actuelle du service.

La même section affiche la dernière pièce enregistrée comme installée, sa référence, son numéro de série et sa date
de pose. Après la pose, le compteur des défauts à traiter repart de zéro ; les signalements antérieurs restent dans
l'historique. Si aucun remplacement n'a encore été consigné, l'équipement installé est indiqué comme non renseigné.

API de consultation : `GET /api/interventions/equipements` (tous les équipements visibles) ou
`GET /api/interventions/equipements?porteur=TN-SOU-001`. Les règles de visibilité existantes des interventions
s'appliquent également à cette fiche.
Un équipement déjà monté avant l'utilisation de la plateforme s'ajoute par le bouton **Inventorier un équipement
installé** (ADMIN/OPERATEUR) ; une nouvelle installation initiale dans un domaine déjà inventorié est refusée.
Les remplacements ultérieurs sont enregistrés par le technicien à la clôture d'une intervention préventive.

**Ce qui compte, et ce qui ne bloque pas.** Les défauts comptés sont les contrôles `A_SURVEILLER` / `REPARATION_NECESSAIRE` *terminés après
la pose courante* (installation initiale ou dernier remplacement) ; le contrôle qui pose la pièce ne compte pas. Une intervention
préventive du même domaine seulement *en cours* ou *planifiée* n'est pas un remplacement : elle ne bloque pas le calcul et
n'apparaît pas dans le suivi tant qu'elle n'est pas terminée. Seule une intervention créée avec « remplacement planifié » donne l'état
« Remplacement planifié / en cours » ; les défauts restent comptés pendant ce temps.

**Équipement non inventorié.** Des contrôles sur un domaine où aucune pièce n'a jamais été inventoriée ne sont pas ignorés : la ligne
existe, porte la mention **Non inventorié** (champ `inventorie=false` de l'API) et dit combien de défauts ont été relevés ; si le seuil
est atteint, la recommandation de remplacement s'affiche quand même, suivie de l'avertissement. Inventorier l'équipement (bouton ci-dessus)
fait compter les défauts depuis sa pose.

**Ordre d'affichage.** Ce qui demande une action vient en premier : remplacement recommandé à traiter ou défaut revenu, puis équipements
non inventoriés avec défauts, remplacements et contrôles de suivi en cours, suivi normal, et enfin les équipements résolus. Une ligne
« Résolue » ne repousse donc plus une recommandation sous la ligne de flottaison.

## Scénario de démonstration : défauts répétés de l'écran de TN-SOU-001

1. Avec le compte opérateur, enregistrer d'abord l'écran actuellement monté sur `TN-SOU-001` (référence et numéro de
   série initiaux) dans **Inventorier un équipement installé**.
2. Planifier pour `TN-SOU-001` un contrôle préventif du domaine **Écran**, affecté au
   technicien.
3. Avec le technicien, démarrer le contrôle, choisir **À surveiller**, écrire un rapport précis (par exemple
   « Image intermittente, connecteur inspecté, défaut à recontrôler »), puis terminer.
4. Répéter le contrôle à une autre date. Si le défaut persiste, choisir **Réparation nécessaire** et décrire le
   diagnostic et l'action dans le rapport.
5. Réaliser un troisième contrôle de l'écran, enregistrer le résultat et clôturer avec un rapport.
6. Revenir à **Interventions** : la section **Équipements à surveiller** regroupe les trois interventions sous
   `TN-SOU-001 · Écran`, affiche les résultats et rapports, puis recommande de planifier le remplacement.
7. Créer une quatrième intervention, saisir **Réparation nécessaire**, cocher le remplacement et enregistrer une
   référence (ex. `ECR-TPOT-24`) et un numéro de série (ex. `SN-ECR-2026-0042`). Clôturer l'intervention.
8. Vérifier que la fiche affiche la nouvelle pièce comme installée, la date de pose, les contrôles et installations conservés
   et zéro défaut à traiter depuis le remplacement. Capturer la recommandation avant remplacement et la fiche après.

Le seuil déclenche une recommandation à l'opérateur ; il ne commande ni achat ni remplacement automatique. La
référence et le numéro de série sont une déclaration du technicien, qui atteste la pose réelle dans son rapport.
L'inventaire des pièces en stock et les bons d'achat restent hors de ce périmètre.

## Planification assistée des tournées

La page **Interventions** propose aux ADMIN et OPERATEUR un planificateur pour les interventions `PLANIFIEE` de la date
sélectionnée. Il réutilise les interventions BF7, l'annuaire existant des techniciens et les positions courantes du
service Parc. Il n'introduit pas de service ni de stockage supplémentaire.

C'est une **aide à la décision** : une suggestion que le planificateur confirme ou non, pas un ordre. La proposition
affecte d'abord les interventions non assignées au technicien actif ayant la plus faible charge du jour (visites du jour
déjà assignées, plus interventions en cours quelle que soit leur date ; les 505 interventions d'une journée sont lues
sans plafond par `GET /api/interventions?datePrevue=`), puis ordonne chaque tournée par priorité décroissante et, à
priorité égale, par plus proche voisin. Les techniciens désactivés ne reçoivent rien. Les interventions assignées à un
technicien désactivé ou absent de l'annuaire sont **comptées et affichées dans un bloc d'alerte**, jamais ignorées en
silence. Le jour, y compris pour refuser une date dans le passé, est celui du fuseau `Africa/Tunis`
(`interventions.fuseau`), quel que soit le fuseau du navigateur. La première visite n'a pas de distance depuis le technicien, car sa position de départ n'est pas
enregistrée. Les distances suivantes sont des distances géographiques à vol d'oiseau entre Porteurs, pas des temps de
trajet routiers.

Chaque affectation suggérée doit être confirmée individuellement ; la confirmation utilise l'API d'assignation BF7. La
proposition ne connaît ni la disponibilité, ni la zone de compétence, ni la durée estimée des visites, ni le trafic.
Elle ne remplace donc pas le jugement du planificateur.

**Démonstration** : créer plusieurs interventions planifiées pour la même date sur des Porteurs de villes différentes,
avec au moins une priorité urgente et deux interventions sans technicien. Dans **Interventions**, ouvrir
**Planifier les tournées**, choisir cette date et comparer l'ordre proposé : l'urgence arrive en premier, puis les arrêts
de priorité égale sont ordonnés selon les distances entre les positions connues. Confirmer une affectation suggérée
individuellement et vérifier qu'elle apparaît assignée dans la liste BF7. Les interventions d'autres dates ne figurent
pas dans la tournée.
