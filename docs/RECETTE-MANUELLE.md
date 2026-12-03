# Recette manuelle — tests 6 à 16

Guide à suivre dans le navigateur, avec votre installation actuelle (vos données sont conservées). Les libellés de boutons,
champs et messages ci-dessous sont ceux de l'interface (relevés dans le code du frontend le 4 novembre 2026).

> **Fiabilité de ce guide.** Il a été rédigé à partir du code (libellés, messages, règles) et de l'état réel de votre base et de vos conteneurs ; les parcours n'ont **pas** été rejoués à l'écran par son auteur.
> Les durées sont celles de la configuration (5 min de silence IA, expiration à 100 s…) ; les messages de Keycloak à la connexion dépendent de sa configuration. Si un texte diffère légèrement d'un « Attendu », notez-le dans « Remarques » plutôt que de conclure KO.

## Préambule — avant de commencer

**Adresse** : <http://localhost:4200>. Après une mise à jour de l'interface, faites **Ctrl + F5** (le frontend a été reconstruit le 04/11).
**Mot de passe de tous les comptes de démo : `demo`**. Pour être connecté à deux comptes en même temps, ouvrez le second dans une
**fenêtre de navigation privée** (Ctrl + Maj + N).

**Votre parc actuel** (29 Porteurs, tous « En service » au dernier relevé) :

| Ville | Porteurs (type) |
|---|---|
| Tunis | TN-TUN-001 (D), TN-TUN-002 (C), TN-TUN-003 (C) |
| Sousse | TN-SOU-001 (B), TN-SOU-002 (C), TN-SOU-003 (D) |
| Sfax | TN-SFX-001 (C), TN-SFX-002 (C), TN-SFX-003 (C), TN-SFX-010 (B) |
| Bizerte | TN-BIZ-001 (B), TN-BIZ-002 (C), TN-BIZ-003 (C) |
| Nabeul | TN-NAB-001 (C), TN-NAB-002 (D), TN-NAB-003 (B), TN-NAB-020 (C) |
| Kairouan / Monastir / Gabès | TN-KAI-001 (C), -002 (B), -003 (C) ; TN-MON-001 (D), -002 (C), -003 (D) ; TN-GAB-001 (C), -002 (D), -003 (D), -009 (B) |
| Autres | TN-GAF-007 (A, Gafsa), TN-SIL-001 (A, « SELIEBA ») |

Les types **A, B, C** ont un écran, le **type D n'en a pas** (aucune panne ni contrôle d'écran possible).
Techniciens existants : `technicien` (compte de démo), `mounir`, `14458072` (vos comptes : ne vous connectez pas avec eux).

**Menu de gauche / haut** selon le compte : `Supervision`, `Tableau de bord`, `Espaces filiales`, `Interventions` (ou `Mes interventions`
pour un technicien), `Incidents` (ou `Mes incidents` pour un technicien), `Gestion du parc`, `Règles d'alerte`, `IA`, `Utilisateurs`. Un responsable de filiale voit son espace
(« Mes écrans », « Mon réseau »…) et `Mes rapports`.

### Commandes PowerShell utiles

Ouvrez PowerShell **à la racine du dépôt** :

```powershell
cd "C:\Users\Administrator\Downloads\porteur-supervision-v0.1\porteur-supervision"
docker ps --format "table {{.Names}}`t{{.Status}}"
```

Conteneurs (noms réels) : `ps-frontend`, `ps-gateway`, `ps-parc`, `ps-telemetry`, `ps-alertes`, `ps-commandes`, `ps-interventions`,
`ps-incidents`, `ps-mailpit`, `ps-rapports`, `ps-utilisateurs`, `ps-ia`, `ps-simulator`, `ps-postgres`, `ps-kafka`, `ps-kafka-ui`, `ps-keycloak`, `ps-mosquitto`.
Les services s'appellent `telemetry-service`, `alert-service`, `ia-service`… pour `docker compose`. **Ne jamais** `docker compose down -v`.

Petit assistant pour lire la base sans afficher le mot de passe (à coller une fois par session PowerShell) :

```powershell
function Sql($requete) {
  $pw = (Select-String -Path .env -Pattern '^POSTGRES_PASSWORD=').Line.Split('=',2)[1]
  docker exec -e PGPASSWORD=$pw ps-postgres psql -U supervision -d supervision -c $requete
}
```

### Règles générales

- **Données permanentes** : une intervention terminée, un équipement inventorié, un compte créé ou une alerte ne se **suppriment pas**
  (on annule ou on désactive). Les pannes de démonstration entrent dans l'historique des alertes et des rapports du jour. Le guide indique
  à chaque fois comment nettoyer ce qui peut l'être (annexe A).
- Les pages Interventions chargent leurs listes à l'ouverture : après une action faite avec un autre compte, cliquez **Actualiser**.
- Les durées affichées dans les listes déroulantes « Durée » viennent de la configuration : **100 secondes**, **5 minutes**, **15 minutes**, **1 heure**.
- Le simulateur envoie une mesure toutes les 5 s ; une journée simulée dure 5 min.
- Si une page reste sur « Chargement… » plus de 10 s : `docker ps` (tous les conteneurs doivent être « Up »), puis `docker logs ps-gateway --tail 30`.

### Ordre conseillé

**15.A** (créer le compte `tech.recette`) → 11 → 12 → 6 → 7 → 8 → 13 → 14 → 9 → 10 → **15.B à 15.D** → **16** (incidents, SLA et escalade ; à faire quand l'IA et le simulateur tournent, avec Mailpit) → **17** (campagnes d'affichage ; après le 16, le simulateur et commande-service en marche) → annexe A (nettoyage).
Les tests 8 et 10 réutilisent la même dégradation de batterie ; le test 14 réutilise l'injection du test 13.

---

## Test 6 — Recommandation de remplacement, remplacement posé, contrôle de suivi

**But** : deux « Réparation nécessaire » depuis la dernière pose → remplacement recommandé ; l'intervention de remplacement pose une pièce ;
un contrôle de suivi conforme passe le suivi à « Résolue ».

**Comptes** : `operateur` (planifie), `technicien` (réalise). Porteur utilisé : **TN-TUN-002** (type C, Tunis), domaine **Réseau**
(un domaine qui existe pour tous les types). *Ces écritures sont permanentes pour ce Porteur et ce domaine.*

### 6.A Inventorier l'équipement (operateur)

1. Connectez-vous avec `operateur` / `demo`, menu **Interventions**.
2. Cliquez **Inventorier un équipement installé**. Un panneau « Inventorier un équipement déjà installé » s'ouvre.
3. Champs : **Porteur** = `TN-TUN-002` ; **Domaine** = `Réseau` ; **Référence** = `ROU-RECETTE-01` ; **Numéro de série** = `SN-ROU-REC-0001`.
4. Cliquez **Enregistrer l’installation**.

**Attendu** : bandeau vert « Équipement installé enregistré dans l’inventaire. ». Une section **Équipements à surveiller** apparaît (ou
s'enrichit) avec la ligne TN-TUN-002 · Réseau : colonne « Pièce actuellement installée » = `ROU-RECETTE-01 · série SN-ROU-REC-0001 · posée le <date du jour>` ;
« Défauts depuis pose » = `0 signalement(s), 0 réparation(s) nécessaire(s)` ; « État du suivi » = `Suivi normal`.

*Erreur fréquente* : si l'équipement du même domaine existe déjà, l'inventaire est **refusé** (c'est voulu) ; choisissez alors un autre Porteur
non inventorié en Réseau.

### 6.B Deux contrôles « Réparation nécessaire »

Répétez **deux fois** (n° 1 puis n° 2) :

1. **Interventions** → **+ Nouvelle intervention**.
2. **Type d’intervention** = `Contrôle préventif planifié` ; **Porteur** = `TN-TUN-002` ; **Priorité** = `Normale` ;
   **Technicien** = `technicien` (choisissez la ligne « … (technicien) ») ; **Date prévue** = laissez la date du jour.
3. Section **Domaines à vérifier** : cochez **Réseau** (et rien d'autre).
4. **Titre** = `Recette 6 - controle reseau n°1` (puis `n°2`). **Description** : facultative.
5. Cliquez **Créer l'intervention**. Bandeau : « Intervention #N créée sur TN-TUN-002, assignée à … ». Notez N.

Puis, dans une **fenêtre privée**, connectez-vous avec `technicien` / `demo` (page d'accueil **Mes interventions**) :

6. Section **À faire (…)** : repérez la carte « TN-TUN-002 · Recette 6 - controle reseau n°1 ». Cliquez **Démarrer** puis, dans la confirmation
   « Démarrer l'intervention sur TN-TUN-002 ? », cliquez **Confirmer**. La carte passe à « En cours ».
7. Cliquez **Terminer**. Dans « Résultat de chaque contrôle », ligne **Réseau** : choisissez **Réparation nécessaire**.
   ⚠ **Ne cochez PAS** « Pièce remplacée pendant cette intervention » (la case n'apparaît qu'avec ce résultat) : on ne remplace rien à ce stade.
8. **Rapport d'intervention (obligatoire)** = `Routeur instable, defaut constate sur site (n°1).` (10 caractères minimum, sinon « 10 caractères au moins. »).
9. Cliquez **Valider la fin** (grisé tant que le résultat et le rapport ne sont pas complets).
   Bandeau : « Intervention #N terminée : merci pour le rapport. »
10. Faites la même chose pour l'intervention n° 2 (rapport `... (n°2).`). Terminez-la **après** la première.

### 6.C Constater la recommandation (operateur)

1. Fenêtre `operateur` → **Interventions** → **Actualiser**.
2. Section **Équipements à surveiller** : la ligne **TN-TUN-002 · Réseau** doit être **la première** (ce qui demande une action passe en tête).

**Attendu** : « Défauts depuis pose » = `2 signalement(s), 2 réparation(s) nécessaire(s)` ; « État du suivi » = `À traiter` ;
colonne « Suite recommandée » : **Remplacement recommandé.** puis « Défauts répétés (3 signalements ou 2 réparations nécessaires depuis la dernière pose) :
planifier une intervention de remplacement. » et un bouton **Planifier le remplacement**. La colonne « Historique » liste `#N2 · jj/mm/aa · Réparation nécessaire`, `#N1 · …`, `Installation initiale`.

### 6.D Planifier le remplacement (operateur)

1. Cliquez **Planifier le remplacement**. Le formulaire s'ouvre **prérempli** : Type = `Contrôle préventif planifié`, Priorité = `Haute`, domaine **Réseau** coché,
   Titre = `Remplacement préventif · Réseau`, Description = « Remplacement recommandé après 2 signalement(s) et 2 réparation(s) nécessaire(s)… »,
   et la note « Cette intervention est liée à la recommandation de remplacement. Après la pose, effectuez un nouveau contrôle et choisissez « Conforme » pour clôturer le suivi. »
   avec la case **Intervention de remplacement liée à cette recommandation** cochée.
2. **Technicien** = `technicien`. Cliquez **Créer l'intervention**. Notez le numéro R.

**Attendu** : après **Actualiser**, la ligne passe à « État du suivi » = `Remplacement planifié` et la recommandation dit « Remplacement planifié (intervention n° R). ».

### 6.E Poser la pièce (technicien)

1. Fenêtre `technicien` → **Actualiser** → carte « Remplacement préventif · Réseau » → **Démarrer** → **Confirmer**.
2. **Terminer** → ligne **Réseau** → résultat **Réparation nécessaire** → cochez **Pièce remplacée pendant cette intervention** → deux champs apparaissent :
   **Référence de la pièce neuve** = `ROU-RECETTE-02` ; **Numéro de série neuf** = `SN-ROU-REC-0002`.
3. Rapport = `Routeur remplace par ROU-RECETTE-02.` → **Valider la fin**.

**Attendu (operateur, après Actualiser)** : pièce installée = `ROU-RECETTE-02 · série SN-ROU-REC-0002 · posée le <date>` ;
compteur **remis à zéro** (`0 signalement(s), 0 réparation(s) nécessaire(s)`) ; « État du suivi » = `Contrôle de suivi attendu` ;
recommandation « Pièce remplacée (intervention n° R) : planifier un contrôle préventif de suivi. » ; l'historique mentionne
« pièce ROU-RECETTE-02 (SN-ROU-REC-0002) ← ancienne pièce ROU-RECETTE-01 (SN-ROU-REC-0001) ».

### 6.F Contrôle de suivi conforme

1. `operateur` : **+ Nouvelle intervention** → Type = `Contrôle préventif planifié` ; Porteur = `TN-TUN-002` ; Technicien = `technicien` ; domaine **Réseau** ;
   Titre = `Recette 6 - suivi apres remplacement` → **Créer l'intervention**. (Créez-la avec **+ Nouvelle intervention**, **pas** avec « Planifier le remplacement » : c'est un simple contrôle, sans remplacement lié.)
2. `technicien` : **Actualiser** → **Démarrer** → **Confirmer** → **Terminer** → Réseau = **Conforme** → rapport `Fonctionnement normal apres remplacement.` → **Valider la fin**.

**Attendu (operateur, Actualiser)** : « État du suivi » = `Résolue` (pastille **verte**) ; recommandation « Contrôle de suivi conforme (intervention n° …) : recommandation résolue. » ;
la ligne **descend en bas** du tableau (les lignes résolues passent en dernier).

**Variante facultative** : un nouveau contrôle « À surveiller » ou « Réparation nécessaire » après la résolution donne « Défaut revenu · à traiter » et remonte la ligne en tête.

**Erreurs de manipulation fréquentes** : oublier de cocher le domaine ; cocher « Pièce remplacée » pendant un contrôle simple (une pièce est alors posée) ; choisir « Conforme » pour
le contrôle qui pose la pièce (la case « Pièce remplacée » n'existe qu'avec « Réparation nécessaire ») ; assigner à un autre technicien que celui connecté ; ne pas cliquer **Actualiser** ;
terminer le contrôle de suivi **avant** le remplacement (il ne compterait pas comme suivi).

**Résultat** : ☐ OK ☐ KO — Remarques : _______________________________________________

---

## Test 7 — Planificateur de tournées

**But** : un technicien proposé pour chaque intervention non assignée, ordre des visites (urgences d'abord, puis proximité), interventions écartées signalées,
techniciens désactivés exclus.

**Compte** : `operateur`. **Préalable** : le compte `tech.recette` (rôle Technicien) créé en **15.A**.

### 7.A Données à créer (operateur)

Créez 5 interventions (**Interventions** → **+ Nouvelle intervention**), toutes avec **Type d’intervention** = `Corrective (problème déjà détecté)`,
**Date prévue** = aujourd'hui, **Description** vide :

| # | Porteur | Priorité | Technicien | Titre |
|---|---|---|---|---|
| 1 | `TN-TUN-002` (Tunis) | `Urgente` | `— à assigner plus tard —` | `Recette 7 - visite 1` |
| 2 | `TN-SFX-001` (Sfax) | `Haute` | `— à assigner plus tard —` | `Recette 7 - visite 2` |
| 3 | `TN-SOU-002` (Sousse) | `Normale` | `— à assigner plus tard —` | `Recette 7 - visite 3` |
| 4 | `TN-BIZ-002` (Bizerte) | `Normale` | `— à assigner plus tard —` | `Recette 7 - visite 4` |
| 5 | `TN-NAB-001` (Nabeul) | `Normale` | **`tech.recette`** | `Recette 7 - visite 5 (technicien a desactiver)` |

Chaque création affiche « Intervention #N créée sur TN-… (à assigner). » (ou « …, assignée à … » pour la 5). Notez les numéros.

### 7.B Proposition

1. Cliquez **Planifier les tournées** (le bouton devient **Masquer les tournées**). Le panneau « Aide à la décision : proposition de tournées » s'ouvre,
   avec l'avertissement « Ceci est une suggestion, pas un ordre… » et le champ **Jour (heure de Tunis)** = aujourd'hui.
2. **Attendu** : un bloc par technicien proposé (titre = son nom), avec « N visite(s) · X km estimés entre sites ». **Vos 4 interventions non assignées sont réparties** entre
   les techniciens actifs (`technicien`, `mounir`, `14458072`, `tech.recette`) en équilibrant leur charge du jour ; « Charge du jour déjà assignée : N intervention(s) … » s'affiche pour qui en a déjà.
3. Dans chaque tournée, vérifiez l'**ordre** : l'**urgence passe d'abord** (« #n · TN-TUN-002 … URGENTE » avant les « NORMALE »), puis la proximité. Le premier arrêt dit
   « Premier arrêt ; position de départ du technicien inconnue. » ; les suivants « Environ X km depuis l'arrêt précédent. ». Chaque ligne non assignée a un bouton
   **Confirmer cette affectation** ; une ligne déjà assignée affiche « Déjà assignée ».
4. Cliquez **Confirmer cette affectation** sur **une seule** visite (la n° 1 par exemple) : message vert « Intervention #N affectée à <nom>. ». Cliquez **Actualiser** sous la liste : la colonne Technicien de cette intervention est renseignée.
   Rien n'est affecté tant que vous ne confirmez pas.
5. Changez le champ **Jour (heure de Tunis)** pour demain : « Aucune intervention planifiée pour le jj/mm/aaaa. » (sauf si vous en avez prévu).

### 7.C Technicien désactivé exclu et intervention écartée

1. Désactivez `tech.recette` (**Utilisateurs** → ligne `tech.recette` → **Désactiver** → **Confirmer**, voir 15.C).
2. Retour **Interventions** → **Planifier les tournées** (ou **Actualiser** dans le panneau).

**Attendu** : **aucun bloc `tech.recette`** n'est plus proposé (l'annuaire des techniciens ne renvoie que les comptes **actifs** : il n'est d'ailleurs plus dans la liste déroulante « Technicien » du formulaire) ;
un encadré orange « 1 intervention(s) écartée(s) de la proposition » avec le texte « Elles sont assignées à un technicien qui n'est plus disponible… À réaffecter par une personne. »
et la ligne « #5 · TN-NAB-001 · NORMALE · assignée à Recette Technicien (**absent de l'annuaire des techniciens**) ». (Le texte « compte désactivé » n'apparaît que si l'annuaire renvoie le compte avec un indicateur d'inactivité, ce qui n'est pas le cas
aujourd'hui : un compte désactivé et un compte inconnu s'affichent donc de la même façon.) L'intervention n'est **pas** reprise dans les tournées : réaffectez-la vous-même depuis la liste (menu « — à assigner — » de la colonne Technicien).

**Erreurs fréquentes** : date prévue différente du jour du panneau (aucune visite proposée) ; créer des interventions déjà assignées (elles ne sont pas « à proposer ») ; confirmer toutes les affectations
(vous réassignez des vrais techniciens) ; oublier que `mounir` et `14458072` sont de vrais comptes : ne confirmez que des affectations à `technicien` ou `tech.recette`, ou annulez ensuite (annexe A).

**Résultat** : ☐ OK ☐ KO — Remarques : _______________________________________________

---

## Test 8 — Fiche Porteur : prédiction et recommandation de maintenance

**Compte** : `operateur` (ou `admin`). **Porteur** : **TN-TUN-002**. Les prédictions existent pour tous les Porteurs supervisés (l'IA tourne).

### 8.A Porteur sain

1. Menu **Supervision**. Cliquez la ligne **TN-TUN-002** dans la liste de droite (ou son point sur la carte). Un panneau de détail s'ouvre (en-tête : le code, croix « × » pour fermer).
2. Descendez à la section **Prédiction IA**.

**Attendu** :
- ligne « **Prédiction actuelle.** Dernière mesure : jj/mm/aaaa hh:mm:ss. Calcul : jj/mm/aaaa hh:mm:ss. » — l'heure de **mesure** et l'heure de **calcul** sont toutes deux affichées (calcul ≥ mesure, écart de quelques secondes) ;
- « **Autonomie prévue** » (ex. `7,3 h`, `45 min` ou `24 h (plafond)`) et « **Risque de panne (1 h)** » en `n/100`, **vert** jusqu'à 40, **orange** de 41 à 70, **rouge** au-delà de 70 ;
- deux phrases d'explication, puis la mention « Autonomie : temps estimé avant 20 % de batterie… Risque : score du modèle non calibré… » ;
- encadré **Aide à la maintenance préventive · Faible** : « Action suggérée : Surveiller · domaine ENERGIE. », liste de facteurs (« Aucun facteur de dégradation notable détecté dans les données récentes. »)
  et la phrase finale « … Vérifier le Porteur avant toute intervention. **La décision finale revient à l’équipe.** » — **sans** lien d'action pour « Surveiller ».
- Les valeurs bougent toutes les ~5 s (rafraîchissement).

### 8.B Porteur qui se dégrade

1. Dans le même panneau, section **Démo** : **Sévérité** = `Critique`, **Durée** = `1 heure`.
2. Cliquez **Dégradation lente de la batterie**. Message : « Dégradation lente de la batterie de TN-TUN-002 : la charge va baisser progressivement ; l’IA doit lever une alerte préventive avant l’alerte « Batterie faible ». »
3. **Attendre 2 à 5 minutes** en gardant le panneau ouvert.

**Attendu** : l'autonomie diminue, le risque monte (la valeur passe orange puis rouge). L'encadré maintenance passe à **Moyen** (« Action suggérée : Inspecter ») puis **Élevé** (« Planifier une intervention »), avec des
facteurs du type « autonomie estimée à 2.4 h avant le seuil de 20 % » (point décimal dans cette phrase), « score BF8 de panne dans l'heure : 45/100 (non calibré) ; sous le seuil d'alerte préventive (70), à inspecter sans alerte » (niveau Moyen
avec un risque entre 40 et 70, sans alerte ouverte), et un lien **Préparer une intervention préventive**.

### 8.C Décision humaine

1. Cliquez **Préparer une intervention préventive** : la page **Interventions** s'ouvre avec le formulaire **prérempli** (Type = Contrôle préventif planifié, Porteur = TN-TUN-002, domaine Énergie et batterie coché,
   Titre = `Contrôle préventif suggéré · ENERGIE`, Priorité = `Haute` si le niveau est Élevé).
2. **Rien n'est créé tant que vous ne cliquez pas « Créer l'intervention »** : cliquez **Annuler** pour vérifier que la recommandation ne déclenche aucune action automatique (la décision reste humaine).

**À la fin** : retour sur la fiche → **Réparer** (restauration complète, batterie remise à 80 %) — sauf si vous enchaînez avec le test 10, qui réutilise cette dégradation.

**Erreurs fréquentes** : attendre trop peu (la dégradation est lente ; la prédiction doit avoir plusieurs mesures) ; choisir la durée `100 secondes` (la panne expire avant l'effet visible) ; confondre l'alerte **préventive** (tag « Préventive (IA) », sévérité Mineure)
avec l'alerte **« Batterie faible »** de règle.

**Résultat** : ☐ OK ☐ KO — Remarques : _______________________________________________

---

## Test 9 — Page IA : évaluation séparée et refus d'un second entraînement

**Compte** : `admin` (seul rôle avec le menu **IA**). Page « IA prédictive ».

### 9.A Évaluation séparée

1. Menu **IA**. Lisez la ligne « Entraînement : jj/mm/aaaa hh:mm:ss · simulation en fonctionnement (≈ 50 000 lignes) + synthétique (16791 lignes) · N lignes. ».
2. Descendez : **quatre blocs d'évaluation** (un par jeu de données et par protocole) :
   « Évaluation chronologique · Simulation en fonctionnement », « Évaluation sur Porteurs exclus · Simulation en fonctionnement »,
   « Évaluation chronologique · Données synthétiques », « Évaluation sur Porteurs exclus · Données synthétiques ».
3. Dans chaque bloc : le statut (`disponible`), les volumes « Apprentissage : N lignes, M Porteurs… » et « Test : … », la période simulée/réelle, un tableau **Fonction / Précision / Rappel / F1 / MAE** et la phrase de limites
   (« Étiquettes du simulateur, sans matériel réel… Embargo chronologique de 24 h simulées… »). Les jeux **synthétique** et **simulation en fonctionnement** ne sont **jamais mélangés** dans une même évaluation.
4. Cliquez **Réentraîner** : le bouton devient « **Entraînement…** » (grisé) pendant **30 à 70 secondes**, puis la date « Entraînement : » est mise à jour et l'« Historique des entraînements » gagne une ligne.

*Limite connue* : le rappel **par type de panne** est calculé et exposé par l'API (`metriques.risque.par_type_panne`) mais **n'est pas affiché** à l'écran.

### 9.B Cas « évaluation indisponible » (facultatif, demande une modification temporaire)

Sur votre installation, la simulation a bien plus de 300 lignes : l'évaluation est donc « disponible » et **vous ne verrez pas** « évaluation indisponible » telle quelle. Pour la voir, modifiez **temporairement** `infra/docker-compose.yml` :
sous le service `ia-service`, dans `environment:`, ajoutez la ligne `IA_LIGNES_REELLES_MIN: 100000`, puis :

```powershell
docker compose up -d --no-deps ia-service
docker ps --filter name=ps-ia          # attendre "(healthy)", environ 1 minute
```

Sur la page **IA**, cliquez **Réentraîner** : les deux blocs « Simulation en fonctionnement » affichent « **évaluation indisponible** Moins de 100000 lignes de simulation en fonctionnement (N) : entraînement sur l'amorçage seul. »
(sans tableau) et la ligne « Entraînement » ne mentionne plus que « synthétique (16791 lignes) ». **Remettez ensuite la configuration** (supprimez la ligne, relancez la même commande, **Réentraîner** une dernière fois).
Ce cas est par ailleurs couvert par un test automatique (`test_validation.py`).

### 9.C Refus d'un second entraînement simultané

Le bouton est grisé dans l'onglet qui a lancé l'entraînement : il faut **deux onglets**.

1. Ouvrez la page **IA** dans l'**onglet A** et dans l'**onglet B** (mêmes identifiants `admin`). Dans l'onglet B, ouvrez les outils (F12) → **Réseau**.
2. Onglet A : cliquez **Réentraîner**. **Dans les secondes qui suivent** (l'entraînement dure 30 à 70 s), onglet B : cliquez **Réentraîner**.
3. **Attendu** : onglet B affiche « **Réentraînement impossible.** » ; dans F12 → Réseau, la requête `entrainement` est en **409** et sa réponse contient `Un entraînement est déjà en cours.` (l'écran affiche un texte générique : c'est le détail HTTP qui prouve le refus).
   L'onglet A termine normalement. Une fois fini, un nouveau clic dans l'onglet B réussit.

```powershell
docker logs ps-ia --since 5m | Select-String "Entraînement"
```

**Erreurs fréquentes** : cliquer dans le même onglet (le bouton est grisé) ; attendre la fin avant le second clic ; l'entraînement **périodique** (toutes les 30 min) peut aussi occuper le verrou : dans ce cas le premier clic lui-même est refusé, réessayez une minute plus tard.

**Résultat** : ☐ OK ☐ KO — Remarques : _______________________________________________

---

## Test 10 — IA arrêtée : alerte préventive « Prédiction indisponible » puis résolue

**But** : sans prédiction fraîche pendant **5 minutes**, l'alerte préventive affiche « Prédiction indisponible » ; après **10 minutes**, elle est résolue.
**Compte** : `operateur`. **Prérequis** : une alerte préventive ouverte (étape 10.A).

### 10.A Obtenir une alerte préventive

1. Reprenez la dégradation du test 8.B sur **TN-TUN-002** (Sévérité `Critique`, Durée `1 heure`, **Dégradation lente de la batterie**) si elle n'est pas déjà active.
2. Menu **Supervision**, panneau **Alertes** (en haut) : attendez la ligne du Porteur avec la pastille **Préventive (IA)** (sévérité **Mineure**) et un message du type « Autonomie prévue 2,4 h, risque 35/100 : … ».
   Délai habituel : **2 à 5 minutes**.
3. Notez l'heure : `Get-Date -Format HH:mm:ss`.

### 10.B Arrêter l'IA

```powershell
Get-Date -Format HH:mm:ss        # T0
docker stop ps-ia
```

Gardez la page **Supervision** ouverte. Le panneau « Porteurs à risque (IA) » affiche « **Service IA injoignable.** ».

### 10.C Attendre et constater

| Moment | Attendu |
|---|---|
| T0 à T0 + 5 min | Le message de l'alerte préventive est **inchangé** |
| **T0 + 5 min (jusqu'à ≈ 5 min 30 s)** | Le message devient « **Prédiction indisponible depuis 5 min (dernier état connu) : Autonomie prévue … ** » (mise à jour en direct, sans recharger ; le chiffre peut être 5 ou 6) ; l'alerte reste **ouverte** |
| **T0 + 10 min (jusqu'à ≈ 10 min 30 s)** | L'alerte **disparaît** de la liste « Alertes » : elle est **résolue automatiquement** |

Vérification du motif de résolution :

```powershell
Sql "select id, porteur_code, statut, resolue_at, resolution_automatique, commentaire_resolution from alertes.alerte where type='PREDICTION' order by id desc limit 3"
```

Attendu : `statut = RESOLUE`, `resolution_automatique = t`, `commentaire_resolution` = « Prédiction indisponible depuis 10 min : alerte clôturée sans confirmation de l'IA » (le nombre peut être 10 ou 11).

> Les vérifications ont lieu toutes les 30 s côté service Alertes : comptez une demi-minute de marge. Le délai de 5 min est `IA_SILENCE_MIN` (réglage actuel : 5).

### 10.D Redémarrer l'IA

```powershell
docker start ps-ia
docker ps --filter name=ps-ia                # "(health: starting)" puis "(healthy)" en ≈ 1 minute
docker logs ps-ia --tail 15
```

**Attendu** : les journaux montrent « Modèles du … rechargés » et la relecture de Kafka ; au bout d'**1 à 2 minutes**, « Porteurs à risque (IA) » se remplit de nouveau, la fiche affiche « Prédiction actuelle. » et — si la dégradation est encore active — une **nouvelle** alerte préventive s'ouvre.
Terminez par la fiche du Porteur → **Réparer**.

**Pendant l'attente** : la batterie dégradée peut passer sous 20 % et ouvrir l'alerte de règle « Batterie faible » (sévérité Majeure) : c'est normal et **sans rapport** avec l'alerte préventive. Ne la comptez pas.

**Erreurs fréquentes** : utiliser une durée de dégradation courte (la panne expire pendant l'attente et l'alerte préventive se résout normalement avant les 10 minutes) ; arrêter `ps-kafka` ou `ps-alertes` au lieu de `ps-ia` ; oublier de relever T0 ;
regarder un autre Porteur que celui de l'alerte.

**Résultat** : ☐ OK ☐ KO — Remarques : _______________________________________________

---

## Test 11 — Espace TPUB « Mes écrans » : nombre de personnes en entier

**Compte** : `resp.tpub` (arrive directement sur **Mes écrans**).

1. Connectez-vous avec `resp.tpub` / `demo`. Titre de la page : « **Mes écrans** ».
2. Zone **Chiffres clés** : quatre tuiles — « Écrans allumés », « Temps d'écran allumé », « **Personnes autour de vos écrans** », « Écrans en mode économie ».
3. Lisez la valeur de « Personnes autour de vos écrans ».
4. Cliquez successivement les boutons de période **Aujourd'hui**, **7 jours**, **30 jours**, **Personnalisée** (renseignez deux dates sur 7 jours au plus de préférence) et relisez la valeur à chaque fois.
5. Dans le texte « En bref », cherchez la phrase « … en moyenne N personnes sont connectées autour d'eux ».
6. Facultatif : bouton **PDF** (« Génération… » puis téléchargement) : la même valeur y figure sans décimale.

**Attendu** : un **entier** (par exemple `37`) — **jamais** `462,1`, `37,5`, etc. — dans la tuile, dans la phrase de synthèse et dans le PDF. Même règle pour « Utilisateurs Wi-Fi » dans « Mon réseau » (`resp.aerolink`).
Survolez la tuile : l'infobulle dit « Personnes connectées au Wi-Fi des Porteurs, en moyenne à tout moment ».

**À savoir** : seuls les espaces TPUB et AEROLINK ont été corrigés. Le rapport PDF de la **Direction** (menu **Tableau de bord** → PDF) écrit encore « Utilisateurs connectés simultanément, en moyenne : n,n » avec une décimale : ce n'est pas le défaut testé ici, notez-le seulement si vous le jugez gênant.

**Erreurs fréquentes** : lire le tableau de bord de la Direction au lieu de « Mes écrans » ; oublier Ctrl + F5 ; comparer à une capture ancienne.

**Résultat** : ☐ OK ☐ KO — Valeur lue : ______ — Remarques : _______________________________________________

---

## Test 12 — Carte : pas de bande grise (Supervision et « Mes écrans »)

**Comptes** : `operateur` (carte de **Supervision**) puis `resp.tpub` (carte de **Mes écrans**, bloc « Carte »). **Ctrl + F5** avant de commencer.

Pour **chaque** carte :

1. Fenêtre du navigateur **maximisée** : regardez le bord **gauche** et le bord droit de la carte : le fond de carte (terre, mer, noms de lieux) doit couvrir **toute la largeur**, sans bande grise.
2. Cliquez plusieurs fois le bouton **−** (en haut à gauche de la carte) jusqu'au minimum : le bouton se grise ; la Tunisie entière reste visible, les pays voisins et la mer apparaissent autour. **Aucune zone grise** à gauche, à droite, en haut ni en bas.
3. Faites glisser la carte avec la souris vers chaque bord : elle s'arrête quand elle atteint la limite, sans dévoiler de gris.
4. **Changez la taille de la fenêtre** : réduisez-la à ~900 px de large (ou touche F12 → icône « appareil » → largeur 1200, 1024, 800), rechargez (F5) et recommencez 1 à 3. Puis agrandissez la fenêtre sans recharger : la carte se réajuste seule.
5. Cliquez un point (Supervision) : le panneau de détail s'ouvre, la carte se rétrécit, **toujours sans bande grise**.

**Attendu** : aucun gris dans aucun de ces cas. Sur une fenêtre très large et peu haute, la carte montre davantage de pays voisins (c'est voulu : il faut pouvoir voir la Tunisie entière).

**Erreurs fréquentes** : tester sans Ctrl + F5 (ancien code en cache) ; confondre la bande grise avec les tuiles qui se chargent (quelques secondes sur une connexion lente : patientez 5 s) ; une carte vide parce qu'Internet est coupé (les tuiles viennent d'OpenStreetMap).

**Résultat** : ☐ OK ☐ KO — Tailles testées : ______ — Remarques : _______________________________________________

---

## Test 13 — Pannes de démonstration groupées

**Compte** : `operateur` ou `admin`. Menu **Supervision**, bloc « **Démo du simulateur · action globale** ».

Champs du bloc : **Cible** (`Tout le parc` / `Une ville` / `Un type de Porteur`), **Ville** (Tunis, Sousse, Sfax, Nabeul, Bizerte, Kairouan, Monastir, Gabès) ou **Type** (Type A à D), **Sévérité** (`Légère`, `Moyenne`, `Critique`), **Durée**
(`100 secondes`, `5 minutes`, `15 minutes`, `1 heure`), cases : **Panne batterie**, **Dégradation lente batterie**, **Écran éteint**, **Débit faible ou hors ligne**, **Capteurs météo**, **Échec de la prochaine commande** ; boutons **Injecter sur la cible** et **Restaurer la cible**.

> Ces pannes entrent dans l'historique des alertes et des rapports du jour (disponibilité du réseau et des écrans) : prévoyez-le si vous consultez les rapports ensuite.

### 13.A Par ville, panne à expiration automatique

1. **Cible** = `Une ville` ; **Ville** = `Sousse` ; **Sévérité** = `Critique` ; **Durée** = `100 secondes`.
2. Cochez **Écran éteint** et **Débit faible ou hors ligne** (décochez la case « Panne batterie » cochée par défaut).
3. Cliquez **Injecter sur la cible** et notez l'heure.

**Attendu immédiat** : message : « **5 panne(s) envoyée(s) à Sousse (critique, 100 secondes). 1 Porteur(s) sans écran ignoré(s).** » — 3 Porteurs à Sousse (SOU-001 B, SOU-002 C, SOU-003 D) : l'écran concerne 2 d'entre eux (le type D est ignoré), le réseau les 3.

**Attendu ensuite** :
- **≈ 35 à 45 s** : les trois Porteurs passent **Hors ligne** (pastille **rouge** `#b91c1c`, filtre « Hors ligne » + 3, tuile « À surveiller » qui monte) ; des alertes « Écran éteint » / « Hors ligne » apparaissent dans « Alertes ».
- **≈ 100 s après l'injection** : la panne **expire seule** ; vers **110 à 120 s** les Porteurs repassent **En service** (pastille verte) et les alertes se résolvent. Aucune action n'est nécessaire.

```powershell
Sql "select code, statut, pannes_simulees from public.porteur where ville='Sousse' order by code"
```
(`pannes_simulees` = `ECRAN,RESEAU` pendant la panne, vide après expiration.)

### 13.B Par type, avec les Porteurs sans écran ignorés

1. **Cible** = `Un type de Porteur` ; **Type** = `Type D` ; **Sévérité** = `Légère` ; **Durée** = `100 secondes` ; cochez seulement **Écran éteint**.
2. **Injecter sur la cible**.

**Attendu** : « **0 panne(s) envoyée(s) à type D (legere, 100 secondes). 7 Porteur(s) sans écran ignoré(s).** » (la sévérité s'écrit en minuscules et sans accent : `legere`, `moyenne`, `critique`) et **aucun** changement d'état (les 7 Porteurs de type D sont ignorés pour l'écran).

### 13.C Sévérités et durées

Refaites 13.A avec **Légère** (Débit faible seulement : les Porteurs restent « En service » mais avec un débit réduit dans la fiche), puis **Moyenne** (débit très réduit), puis **Critique** (hors ligne). Essayez aussi `5 minutes` : l'expiration se produit à 5 minutes.
La panne **Capteurs météo** (seule) : dans la fiche d'un Porteur, les dernières mesures montrent une température de −99 °C, humidité et vent à 0, jusqu'à expiration.

### 13.D Restauration

1. Réinjectez 13.A avec `15 minutes`, puis **avant l'expiration** cliquez **Restaurer la cible** (mêmes Cible / Ville).
2. **Attendu** : « **Restauration envoyée à 3 Porteur(s) de Sousse.** » ; les Porteurs repassent **En service** en moins de 30 s, sans attendre l'expiration. La restauration remet aussi la batterie simulée à 80 % et efface tous les défauts forcés.

### 13.E Plafond de commandes

Le plafond par défaut (**200 commandes**) ne peut **pas** être atteint avec 29 Porteurs (maximum 6 pannes × 29 Porteurs − les écrans de type D = 167). Pour le voir, **modifiez temporairement** `infra/docker-compose.yml` :
sous `telemetry-service`, dans `environment:`, ajoutez `DEMO_MAX_COMMANDES_GROUPE: 20`, puis :

```powershell
docker compose up -d --no-deps telemetry-service
```

Attendez que `docker ps --filter name=ps-telemetry` soit « Up » (≈ 20 s), rechargez la page, puis :

1. **Cible** = `Tout le parc`, une seule panne cochée (par exemple **Capteurs météo**), **Injecter sur la cible**.
2. **Attendu** : message **rouge** « **Cette demande enverrait 29 commandes (maximum 20) : réduisez la portée, le nombre de pannes ou ciblez une ville ou un type.** » ; **aucun** Porteur n'est touché (refus avant tout envoi).
3. **Cible** = `Une ville` / `Sousse` avec la même case : accepté (3 commandes).

**Remettez la configuration** : supprimez la ligne, puis relancez `docker compose up -d --no-deps telemetry-service`. **Attention** : une fois le plafond remis à 200, **ne cliquez pas** « Injecter sur la cible » avec « Tout le parc » (vous perturberiez les 29 Porteurs).

**Erreurs fréquentes** : laisser **Panne batterie** cochée sans le vouloir (elle abaisse la charge et ouvre des alertes « Batterie faible » qui durent après l'expiration) ; choisir `Tout le parc` par réflexe ; ne pas attendre l'expiration complète avant de conclure ;
confondre la durée en secondes **réelles** (100 s) et le temps simulé ; oublier que `Type D` n'a pas d'écran.

**Résultat** : ☐ OK ☐ KO — Remarques : _______________________________________________

---

## Test 14 — Pannes simulées invisibles pour un responsable de filiale

**Comptes** : `operateur` (voit les pannes) et `resp.tpub` (ne doit pas les voir). *Un responsable de filiale n'a aucune page affichant la liste des Porteurs : la preuve se lit dans la réponse de l'API.*

### 14.A Créer une panne visible

1. `operateur` → **Supervision** → bloc « Démo du simulateur · action globale » : **Une ville** / `Sousse` / `Critique` / `15 minutes`, cases **Écran éteint** et **Capteurs météo**, **Injecter sur la cible**.
2. Cliquez la ligne **TN-SOU-001** : dans la section **Démo** de la fiche, la ligne « **Pannes simulées actives : CAPTEURS_METEO, ECRAN** » est affichée (attendre ≈ 10 s). Au survol du point sur la carte, l'infobulle mentionne « Panne simulée ».

### 14.B Lire l'API avec le jeton de l'opérateur

1. Toujours connecté en `operateur`, touche **F12** → onglet **Réseau** → rechargez la page → cliquez une requête `porteurs` → **En-têtes de la requête** → ligne `Authorization: Bearer eyJ…` : copiez **tout ce qui suit « Bearer »**.
2. Dans PowerShell (le jeton expire en **5 minutes**) :

```powershell
$jeton = Read-Host "Jeton (sans le mot Bearer)"
$p = curl.exe -s -H "Authorization: Bearer $jeton" http://localhost:8080/api/porteurs | ConvertFrom-Json
$p | Where-Object { $_.code -eq 'TN-SOU-001' } | Select-Object code, statut, @{n='pannesSimulees';e={ $_.pannesSimulees -join ',' }}
```

**Attendu** : `pannesSimulees` = `CAPTEURS_METEO,ECRAN`.

### 14.C Même lecture avec le jeton de resp.tpub

1. Fenêtre **privée** : connectez-vous avec `resp.tpub` / `demo`, F12 → **Réseau**, rechargez, ouvrez n'importe quelle requête vers `localhost:8080/api/…`, copiez son jeton.
2. Relancez les trois commandes ci-dessus avec ce jeton.

**Attendu** : la ligne TN-SOU-001 est bien renvoyée (statut inclus) mais `pannesSimulees` est **vide**. Faites de même avec `resp.aerolink` : vide aussi.

*Exception normale* : `resp.tpot` (« chef des opérateurs », il voit tout) **voit** les pannes, comme l'opérateur.

Contrôle à la source (la panne est bien stockée) : `Sql "select code, pannes_simulees from public.porteur where code='TN-SOU-001'"`.

Terminez par **Restaurer la cible** (Sousse).

**Erreurs fréquentes** : jeton expiré (réponse 401 : recopiez-en un) ; coller « Bearer » dans le jeton ; tester après l'expiration de la panne (15 minutes) ; chercher la panne dans l'interface du responsable (elle n'y figure pas par construction).

**Résultat** : ☐ OK ☐ KO — Remarques : _______________________________________________

---

## Test 15 — Page Utilisateurs

**Compte** : `admin`. Menu **Utilisateurs** (page « Utilisateurs — Comptes Keycloak du realm tukhnanutha. Pas de suppression : un compte se désactive. »).

### 15.A Liste et création

1. La liste affiche une ligne par compte : colonnes **Identifiant, Nom, Rôle, Statut**. **Attendu** : vos comptes (`admin` avec la mention « vous », `operateur`, `technicien`, `direction`, `resp.*`, `mounir`, `14458072`) avec « Actif » ; la page ne reste **pas** sur « Chargement… ».
2. Cliquez **+ Nouveau compte**. Champs : **Identifiant** = `tech.recette` (3 à 50 caractères, lettres sans accent, chiffres, `.`, `-`, `_`) ; **Prénom** = `Recette` ; **Nom** = `Technicien` ; **Email** = `tech.recette@demo.tn` ; **Rôle** = `Technicien`
   (liste : Administrateur, Opérateur, Responsable filiale, Technicien, Direction ; **Filiale** n'apparaît que pour « Responsable filiale »).
3. Cliquez **Créer le compte**.

**Attendu** : bandeau vert « **Compte tech.recette créé.** » et un encadré « **Mot de passe temporaire de tech.recette : `xxxxxxxx`** » (« À transmettre à l'utilisateur : il ne sera plus affiché »). Cliquez **Copier** (devient « Copié »), **collez-le dans un bloc-notes**,
puis **J'ai transmis le mot de passe**. La nouvelle ligne apparaît avec « Technicien » et « Actif ».

### 15.B Première connexion du nouveau compte

Fenêtre **privée** → <http://localhost:4200> → page de connexion Keycloak (en français) : identifiant `tech.recette`, mot de passe temporaire. Keycloak exige **un nouveau mot de passe** (saisissez-le deux fois, par exemple `Recette-2026!`), puis l'application s'ouvre sur **Mes interventions** (aucune intervention : « Aucune intervention à faire. »).
Si vous avez fait le test 7, vous y voyez l'intervention n° 5.

### 15.C Désactivation

1. Retour sur **Utilisateurs** (compte `admin`) → ligne `tech.recette` → **Désactiver**. La ligne affiche « Désactiver tech.recette ? » avec **Confirmer** et **Annuler** : cliquez **Confirmer**.
2. **Attendu** : bandeau « **Compte tech.recette désactivé : il ne peut plus se connecter.** » ; la ligne devient grisée, Statut = « **Désactivé** », le bouton devient **Réactiver**.
3. Contrôles de garde : pour votre propre ligne `admin`, les boutons **Désactiver** et **Rôle** sont **grisés** (infobulles « Vous ne pouvez pas désactiver votre propre compte » / « … changer votre propre rôle »).

### 15.D Connexion refusée

1. Dans la fenêtre privée où `tech.recette` était connecté, **se déconnecter** ou fermer la fenêtre ; ouvrez une **nouvelle** fenêtre privée → <http://localhost:4200> → identifiant `tech.recette` et son mot de passe.
2. **Attendu** : la connexion est **refusée** par Keycloak (message d'erreur sur la page de connexion, du type « Compte désactivé, contactez votre administrateur » ou « Identifiant ou mot de passe invalide » selon la configuration) ; l'application ne s'ouvre pas.
   *Une session déjà ouverte avant la désactivation peut rester valide jusqu'à 5 minutes (durée du jeton), puis l'accès est coupé.*

### 15.E Réactivation et autres boutons (facultatif)

- **Réactiver** → **Confirmer** → « Compte tech.recette réactivé. » ; il peut de nouveau se connecter.
- **Rôle** → liste de rôles (et filiale si « Responsable filiale ») → **Enregistrer** → « Rôle de tech.recette : … ».
- **Mot de passe** → « Remplacer son mot de passe par un mot de passe temporaire ? » → **Confirmer** : un nouvel encadré de mot de passe temporaire s'affiche.
- Création d'un doublon (même identifiant ou même email) : message d'erreur « L'identifiant ou l'email est déjà utilisé ».
- Si la page affiche « Keycloak a refusé l'opération : le compte de service de la gestion des utilisateurs n'a pas les droits requis… », voir `docs/securite.md` (« Diagnostic »).

**Erreurs fréquentes** : accents ou espaces dans l'identifiant ; oublier de copier le mot de passe temporaire avant de fermer l'encadré (il ne s'affiche plus ; utilisez le bouton **Mot de passe** pour en générer un autre) ; tester le refus sans quitter la session ouverte ;
ne pas choisir de filiale pour un responsable.

**Résultat** : ☐ OK ☐ KO — Remarques : _______________________________________________

---

## Test 16 — Incidents, SLA et escalade (BF11) : parcours complet

**But** : suivre un incident du premier signal à la résolution, avec les compteurs SLA, les escalades (notification et e-mail), le lien avec une intervention, les périmètres par rôle et les indicateurs.
**Comptes** : `operateur`, `technicien`, `admin`, `resp.tpot`, `direction`, `resp.tpub`, `resp.aerolink`. **Porteur** : **TN-SOU-002** (type C, écran) — un Porteur sain de votre parc.
**Durée** : environ 20 minutes. **Boîte e-mail de démonstration** : <http://localhost:8025> (Mailpit ; aucun e-mail ne sort de la machine).

> **Données permanentes** : un incident, ses alertes, l'intervention créée et les e-mails ne se suppriment pas (l'incident se résout, l'intervention se termine). Les incidents entrent dans le « Tableau de bord » du jour.
> **Avant de commencer** (une fois par installation existante) : le client Keycloak et le conteneur doivent être en place, voir `docs/incidents.md` § « Installation sur une pile existante » ; `docker ps` doit montrer `ps-incidents` et `ps-mailpit`.

Ouvrez trois fenêtres : A = `operateur` (fenêtre normale), B = `resp.tpot`, C = `direction` (fenêtres de navigation privée, Ctrl + Maj + N). Mot de passe `demo`. Dans chaque fenêtre, menu **Incidents** (un technicien : **Mes incidents**).
Une pastille sur le menu **Incidents** indique le nombre d'incidents à acquitter (rouge s'il y en a un de priorité Critique).

### 16.A Raccourcir les délais SLA pour la démonstration (admin)

1. Fenêtre D (privée) : `admin` → **Incidents** → bouton **Délais SLA**. Le panneau « **Délais SLA par priorité** » liste Critique, Haute, Moyenne, Basse avec **Acquittement (min)** et **Résolution (min)** (par défaut Critique 15 / 240, Haute 30 / 480, Moyenne 120 / 1440, Basse 480 / 4320).
2. Pour **Haute** : Acquittement = `2`, Résolution = `6` → **Enregistrer**. Message : « **Délais de la priorité Haute enregistrés : ils s’appliquent aux incidents ouverts à partir de maintenant.** »
3. Essayez Acquittement = `10`, Résolution = `5` → **Enregistrer** : « **Le délai d’acquittement doit être d’au moins une minute et inférieur au délai de résolution.** » (rien n'est enregistré).
4. Connectez-vous avec `operateur` et essayez d'ouvrir **Incidents** : le bouton **Délais SLA** n'existe pas pour lui (seul l'administrateur règle les SLA).

**Attendu** : délais acceptés pour l'admin uniquement, valeurs incohérentes refusées.

### 16.B Provoquer une panne et constater l'incident (fenêtre A)

1. Menu **Supervision** → cliquez **TN-SOU-002** → section **Démo** : **Sévérité** = `Critique`, **Durée** = `1 heure` → bouton **Panne batterie**. La charge tombe à 15 %.
2. Notez l'heure : `Get-Date -Format HH:mm:ss`. Menu **Incidents** (bouton **Actualiser** si besoin) : en 10 à 20 secondes une ligne **INC-xxxx · TN-SOU-002** apparaît, priorité **Haute** (alerte majeure « Batterie faible » à 20 %), statut **Ouvert**.
3. Colonne **Acquittement** : « **Reste 1 min 40 s** » (valeur donnée à titre d'exemple) qui décompte à la seconde (vert, puis orange sous 15 minutes — ici, orange tout de suite), colonne **Résolution** : « **Reste 5 min …** ». Tuiles : « Incidents actifs », « **À acquitter** » = 1.
4. Les fenêtres B et C voient la même ligne **sans actualiser** (temps réel).

**Attendu** : **un seul** incident pour le Porteur, même si une seconde alerte arrive (écran, débit, alerte préventive de l'IA) : elle se range dans le même incident (nombre d'alertes dans la fiche).

### 16.C Rappel et escalades (e-mail et notification)

Sans rien acquitter, attendez en surveillant les fenêtres et Mailpit (délais de 16.A ; les paliers sont vérifiés toutes les 30 s, comptez jusqu'à 30 s de plus) :

| Moment après l'ouverture | Fenêtre A (`operateur`) | Fenêtre B (`resp.tpot`) | Fenêtre C (`direction`) | Mailpit |
|---|---|---|---|---|
| ≈ 1 min 20 s (2/3 de 2 min) | Bandeau en haut à gauche « **Rappel** : « Rappel : l'incident INC-xxxx (Haute) sur TN-SOU-002 n'est pas encore acquitté. » + lien **Voir** | rien | rien | « [Supervision] Rappel — incident INC-xxxx (Haute) à acquitter sur TN-SOU-002 » aux **opérateurs** (`operateur@demo.tukhnanutha.tn`…) |
| > 2 min | rien de plus | « **Escalade niveau 1** : l'incident INC-xxxx (Haute) sur TN-SOU-002 n'a pas été acquitté dans le délai. » | rien | « [Supervision] Escalade niveau 1 — incident INC-xxxx (Haute) non acquitté sur TN-SOU-002 » à `resp.tpot@demo.tukhnanutha.tn` seulement |
| > 6 min | rien | rien | « **Escalade niveau 2** : l'incident INC-xxxx (Haute) sur TN-SOU-002 n'est pas résolu dans le délai. » | « [Supervision] Escalade niveau 2 — incident INC-xxxx (Haute) non résolu sur TN-SOU-002 » à `direction@demo.tukhnanutha.tn` seulement |

Dans la liste, la colonne **Acquittement** devient « **Dépassé de … min** » en rouge, et la colonne **Escalade** affiche « **Escalade niveau 1** » puis « **Escalade niveau 2** ».
Ouvrez un e-mail dans Mailpit : « Bonjour, … », Incident, Porteur, Priorité, Statut, Ouvert le (heure de Tunis), échéances (« dépassée de … »), la liste des alertes et le lien « Ouvrir l'incident : http://localhost:4200/incidents/N ».

> Si le rappel n'est pas parti à temps (passage manqué, service arrêté), il est envoyé avec l'escalade 1, dans le même passage : à ce moment-là, les opérateurs reçoivent le rappel et le responsable TPOT l'escalade 1.
> Chaque palier n'est envoyé **qu'une fois** : rechargez Mailpit plusieurs minutes plus tard, il n'y a pas de doublon.

**Attendu** : un rappel, une escalade 1, une escalade 2, chacun au bon destinataire seulement, une seule fois.

### 16.D Prise en charge : acquitter, intervention, résolution (A et technicien)

1. Fenêtre A → ligne de l'incident → **Ouvrir**. La fiche affiche « **INC-xxxx · TN-SOU-002** », la priorité, le statut **Ouvert**, deux cartes « **Délai d’acquittement** » et « **Délai de résolution** », les sections « Alertes (n) », « Interventions liées (0) » (« Aucune intervention n’est liée à cet incident. ») et « Chronologie ».
2. Cliquez **Acquitter** : « **Incident acquitté.** » ; statut **Acquitté** ; la carte d'acquittement indique « Acquitté par operateur à HH:MM ». (Un acquittement après l'échéance compte comme « manqué » dans les indicateurs.)
3. Cliquez **Créer une intervention** : la page **Interventions** s'ouvre avec le formulaire prérempli — note « **Depuis l'incident #N.** », Porteur = TN-SOU-002, titre « Incident INC-xxxx : Batterie… ». Choisissez le **Technicien** = `technicien` → **Créer l'intervention**.
4. Retour sur l'incident (**Incidents** → **Ouvrir**) : statut **En intervention**, section « Interventions liées (1) » : « Intervention n° … · technicien · PLANIFIEE ».
5. Fenêtre `technicien` : menu **Mes incidents** (et non « Incidents ») : l'incident est listé ; en l'ouvrant, les alertes montrent leurs **messages** mais aucun bouton d'action (ni Acquitter, ni Créer une intervention, ni note). **Mes interventions** → **Démarrer** → **Confirmer** → **Terminer** (rapport : `Batterie controlee, remplacee`) → **Valider la fin** (si un résultat de contrôle est demandé, choisissez « Conforme »).
6. Fenêtre A, fiche de l'incident (rechargement automatique ≤ 30 s ou **F5**) : l'intervention passe à TERMINEE. La fin de l'intervention répare le Porteur dans le simulateur (batterie remplacée, remise à 80 %) : attendez quelques secondes que l'alerte « Batterie faible » se résolve d'elle-même (sinon, sur la fiche du Porteur, bouton **Réparer**).
7. Quand toutes les alertes sont résolues et l'intervention terminée, un bandeau apparaît : « **Résolution proposée : toutes les alertes sont résolues** et aucune intervention n’est en cours. Les escalades sont arrêtées… » avec le bouton **Résoudre l’incident**.
8. Cliquez **Résoudre l’incident** : le champ « Commentaire de résolution (10 caractères au moins) » ; saisissez `court` → le bouton **Confirmer la résolution** reste grisé ; saisissez `Batterie remplacee sur site` → **Confirmer la résolution** : « **Incident résolu.** » ; statut **Résolu**, ligne « Résolution : … ». L'incident disparaît de la liste « Incidents actifs seulement » (décochez la case pour le revoir).
9. Facultatif : en haut de la chronologie, **Ajouter une note** → `Technicien prevenu` → **Ajouter la note** : une ligne « (operateur) » apparaît.

**Attendu** : statuts Ouvert → Acquitté → En intervention → Résolu ; la résolution n'est jamais automatique.

### 16.D bis Résolution sans acquittement et résolution groupée (operateur, admin)

1. **Résolution proposée sans acquittement.** Provoquez une panne courte sur un Porteur sain (durée `100 secondes`) et **n'acquittez pas** l'incident. Quand l'alerte se résout d'elle-même, l'incident reste **Ouvert** mais affiche le bandeau « **Résolution proposée : toutes les alertes sont résolues** », la liste indique « résolution proposée », et **plus aucun rappel ni escalade** ne part (surveillez Mailpit au-delà des délais de 16.A). Les boutons **Résoudre** et **Résoudre l'incident** sont disponibles **sans passer par Acquitter**. Résolvez avec un commentaire d'au moins 10 caractères.
2. **Acquittement manqué.** Si l'échéance d'acquittement était passée, la section « Incidents et SLA » du Tableau de bord (16.G) compte l'acquittement de cet incident comme **manqué**.
3. **Alerte qui revient.** Sur un incident ouvert dont la résolution est proposée, réinjectez la panne avant de résoudre : le bandeau disparaît et les escalades reprennent.
4. **Action groupée.** Avec `operateur` (ou `admin`), page **Incidents** → bouton **Résoudre les incidents dont toutes les alertes sont résolues**. Le panneau « Résolution groupée » affiche « **N incident(s)** vont être résolus… » ; le bouton « **Confirmer : résoudre N incident(s)** » reste grisé tant que le commentaire (10 caractères au moins, par exemple `recette : données de test`) n'est pas saisi. Après confirmation : « **N incident(s) résolu(s).** ». Les incidents dont une alerte est encore active ne sont pas touchés. `direction` et les responsables de filiale n'ont pas ce bouton.

**Attendu** : un incident dont toutes les alertes sont résolues cesse d'escalader et se résout sans acquittement ; l'action groupée ne résout que ceux-là, avec le nombre annoncé.

### 16.E Réouverture et clôture

1. Réinjectez **Panne batterie** sur TN-SOU-002 (Supervision, fiche du Porteur) **avant 24 h** : l'incident **résolu** est **rouvert** (statut **Ouvert**, « rouvert 1 fois » dans la liste et la fiche, nouveau décompte complet, ligne de chronologie « Incident rouvert : la panne est revenue (réouverture n° 1). Nouveaux délais SLA. »). Il ne se crée **pas** un second incident.
2. Résolvez-le de nouveau (**Acquitter**, **Résoudre**, comme en 16.D) puis **Réparer** le Porteur.
3. **Clôture automatique** : 24 heures après la résolution (le statut devient **Clôturé** si la panne n'est pas revenue). Ce délai est `INCIDENTS_DELAI_CLOTURE` (`PT24H`) : pour le voir sans attendre, ajoutez `INCIDENTS_DELAI_CLOTURE=PT2M` dans `.env`, exécutez `docker compose up -d --no-deps incident-service`, résolvez un incident, attendez ≈ 3 minutes (vérification toutes les minutes), puis retirez la ligne et relancez la même commande. Une nouvelle panne sur un incident **clôturé** ouvre un **nouvel** incident.

### 16.F Périmètres par rôle (reprenez un incident qui contient une alerte batterie et une alerte écran)

| Compte | Ce qu'il voit |
|---|---|
| `operateur`, `admin`, `direction`, `resp.tpot` | tous les incidents ; `direction` et `resp.tpot` n'ont **aucun** bouton d'action |
| `resp.tpub` | l'incident, mais **seulement l'alerte « Écran éteint »** ; aucune ligne de chronologie mentionnant la batterie |
| `resp.sphair` | l'incident avec les seules alertes **batterie** |
| `resp.aerolink` | **ne voit pas** l'incident (liste vide) ; l'adresse `/incidents/N` répond « **Incident introuvable ou hors de votre périmètre.** » |
| `technicien` non assigné | liste vide dans **Mes incidents** |

Menu : un responsable de filiale voit **Incidents** dans son menu réduit ; le technicien voit **Mes incidents**.

### 16.G Indicateurs (BF10)

1. `direction` → **Tableau de bord** → période **Aujourd'hui** : la section « **Incidents et SLA** » donne « incidents sur la période », « SLA d'acquittement respecté », « SLA de résolution respecté », « délai moyen d'acquittement / de résolution », « incidents escaladés (n jusqu'à la Direction) », puis les tableaux **Par priorité**, **Par filiale** et **Par technicien** (`technicien` apparaît après 16.D).
   L'incident acquitté après son échéance compte comme « manqué ».
2. `resp.tpub` → **Mes écrans** : une phrase de synthèse sur les incidents, les tuiles « SLA d'acquittement respecté » / « SLA de résolution respecté » et le tableau « Incidents et SLA par priorité » (pas de détail par technicien). `resp.tpot` → **Mes opérations** : en plus, « Incidents et SLA par technicien ».
3. Boutons **PDF** et **Excel** : une section / feuille « **Incidents et SLA** » ; absentes pour `resp.tdc`.

### 16.H Remettre les délais par défaut (admin) — obligatoire

`admin` → **Incidents** → **Délais SLA** → **Haute** : Acquittement = `30`, Résolution = `480` → **Enregistrer**. Retirez aussi `INCIDENTS_DELAI_CLOTURE` de `.env` si vous l'avez ajouté (16.E).

**Erreurs fréquentes** : oublier 16.H (les prochains incidents Haute escaladeraient en quelques minutes) ; panne trop courte (`100 secondes` : l'alerte se résout avant l'escalade) ; regarder Mailpit sur un autre port que 8025 ; attendre sans actualiser la page dans une fenêtre dont la connexion temps réel a été coupée (le texte « serveur injoignable » s'affiche dans la console du navigateur, F5 règle le problème).

**Résultat** : ☐ OK ☐ KO — Remarques : _______________________________________________

---

## Test 17 — Campagnes d'affichage TPUB (BF12) : parcours complet

**But** : créer une campagne, la valider sans conflit, la voir diffusée sur les écrans à l'heure simulée, provoquer une interruption, lire les résultats et le rapport PDF, vérifier les rôles.
**Comptes** : `resp.tpub`, `operateur`, `admin`, `direction`, `resp.aerolink`, `technicien`. **Porteurs** : les écrans de **Sousse** (par exemple **TN-SOU-002**, type C). **Durée** : environ 25 minutes.

> **Données permanentes** : l'annonceur, la campagne (elle se termine à sa date de fin ou se supprime tant qu'elle est en brouillon), le visuel, les commandes de diffusion, l'interruption et l'incident ne se suppriment pas.
> **Avant de commencer** (une installation existante) : `infra/keycloak/activer-campagnes.sh`, `CAMPAGNES_CLIENT_SECRET` dans `.env`, puis `docker compose up --build -d` ; `docker ps` doit montrer `ps-campagnes`. Voir `docs/campagnes.md`.
> **Heure** : les créneaux suivent l'**heure simulée** (accélération 288 sous Docker) ; la fiche d'un Porteur montre son heure simulée. Choisissez un créneau qui contient l'heure simulée actuelle, ou attendez qu'elle l'atteigne.
> **Visuel** : tout PNG ou JPEG d'au moins 640 × 360 pixels et 5 Mo au plus.

### 17.A Annonceur et brouillon (resp.tpub)

1. Connectez-vous avec `resp.tpub` (mot de passe `demo`) : le menu contient **Campagnes** (en plus de « Mes écrans », « Mes rapports »…).
2. **Campagnes** → **Annonceurs** → remplissez **Nom de l'annonceur** (`Café Médina`), **Nom du contact**, **E-mail du contact**, **Téléphone du contact**, **Secteur d'activité** → **Créer l'annonceur**. Il apparaît dans **Liste des annonceurs**.
3. Retour à **Campagnes** → **Nouvelle campagne** : **Annonceur** = Café Médina, **Titre de la campagne** = `Recette BF12`, **Date de début** = aujourd'hui, **Date de fin** = dans 2 jours. Dans **Créneaux horaires quotidiens**, un créneau **Début** / **Fin** qui couvre l'heure simulée actuelle ; **Ajouter un créneau** pour un second (facultatif).
4. **Ciblage des écrans** : **Villes** = `Sousse`. **Visuel de la campagne** : choisissez l'image (un aperçu s'affiche). **Enregistrer le brouillon**.
5. Attendu : la campagne est « Brouillon » ; essayez un fichier texte renommé `.png` : refusé avec un message clair (400). **Valider la campagne** est grisé tant qu'il n'y a pas de visuel.

### 17.B Conflit (resp.tpub)

1. Créez une seconde campagne `Recette BF12 bis` avec le **même créneau**, le même ciblage (Sousse) et un visuel. **Enregistrer le brouillon**.
2. **Vérifier les conflits** : la liste **Écrans de la campagne** indique les écrans en conflit, avec la campagne et le créneau en cause.
3. **Valider la campagne** `Recette BF12` d'abord : elle passe « Planifiée » (la liste d'écrans est figée). Puis **Valider la campagne** sur `Recette BF12 bis` : **refusée** avec le détail des conflits (409). Modifiez son créneau ou son ciblage jusqu'à ce que **Vérifier les conflits** soit vide (ou laissez-la en brouillon).

### 17.C Diffusion automatique (resp.tpub, operateur)

1. Quand l'heure simulée entre dans le créneau, `Recette BF12` passe **En cours** (liste **Campagnes**).
2. `operateur` → fiche d'un écran de Sousse → **Commandes** : une commande « Changer le contenu de l'écran » apparaît, auteur `service-account-campagne-service`, statut qui passe à Exécutée. Le contenu affiché de l'écran est celui de la campagne.
3. À la fin du créneau (heure simulée), une seconde commande remet le contenu par défaut.
4. Les Porteurs sans écran (type D), en maintenance ou hors ligne ne reçoivent pas de commande.

### 17.D Interruption et incident (operateur, resp.tpub)

1. Pendant le créneau, `operateur` → **Supervision** → **Pannes de démonstration** : provoquez une panne d'**écran** sur un écran ciblé de Sousse.
2. `resp.tpub` → **Campagnes** → `Recette BF12` → **Résultats de diffusion**, tableau **Interruptions** : une ligne (écran, ville, cause « Panne d'écran », début, « en cours »).
3. **Incidents** (operateur) : l'incident de cet écran est au moins de priorité **Haute** et mentionne la campagne. Réparez la panne (**Réparer**) : l'interruption reçoit une fin et une durée.

### 17.E Résultats et rapport PDF (resp.tpub, admin, direction)

1. **Résultats de diffusion** : chiffres clés (heures prévues et diffusées, taux, audience estimée), tableaux **Par ville** et **Par écran**, **Interruptions**.
2. **Télécharger le rapport PDF** : le fichier contient annonceur, campagne, période, créneaux, chiffres clés, heures par ville et par écran, audience, interruptions.
3. `admin` ouvre la même fiche avec les **mêmes boutons** que `resp.tpub` (**Nouvelle campagne**, **Valider la campagne**, **Suspendre**…) : l'administrateur gère les campagnes au même titre que le responsable TPUB. `direction` l'ouvre en **lecture seule** (pas de **Valider**, **Suspendre**, **Nouvelle campagne**) et voit le menu **Campagnes**.

### 17.F Suspension, reprise, prolongation (resp.tpub)

**Suspendre** `Recette BF12` : l'écran revient au contenu par défaut ; **Reprendre** : la diffusion reprend au prochain passage du créneau (refusée avec la liste des conflits si un écran est entre-temps pris). **Prolonger jusqu'au** une nouvelle date → **Prolonger la campagne**.

### 17.G Rôles

| Compte | Attendu |
| --- | --- |
| `admin` | Menu **Campagnes** avec **Nouvelle campagne**, validation, suspension : mêmes droits que `resp.tpub` |
| `operateur`, `direction` | Menu **Campagnes** en lecture ; pas de **Nouvelle campagne** ; une création par l'API répond 403 |
| `resp.aerolink`, `technicien` | Pas de menu **Campagnes** ; `/campagnes` renvoie à leur page d'accueil ; l'API répond 403 |

## Annexe A — Nettoyage après la recette

Ce qui **peut** être défait :

| Élément | Comment |
|---|---|
| Incident et intervention du test 16 | l'incident se **résout** (16.D, ou **Résoudre les incidents dont toutes les alertes sont résolues** pour plusieurs à la fois, 16.D bis) et se clôture seul après 24 h ; l'intervention se termine ou s'**annule** ; remettre les SLA par défaut (16.H) |
| Interventions encore ouvertes (7, 6.D/6.F si inachevées) | **Interventions** (operateur) → ligne → **Annuler** → motif `recette` → **Confirmer l'annulation** |
| Pannes de démonstration | Supervision → **Restaurer la cible** (Sousse), ou fiche d'un Porteur → **Réparer** |
| Dégradation de TN-TUN-002 (tests 8 et 10) | Fiche du Porteur → **Réparer** |
| Campagnes du test 17 | **Suspendre** puis laisser la date de fin passer (ou **Supprimer le brouillon** pour la campagne `bis`) ; l'annonceur peut être désactivé dans **Annonceurs** ; panne d'écran : **Réparer** |
| Compte `tech.recette` | **Désactivé** (15.C) — ne se supprime pas |
| Configuration temporaire (9.B, 13.E) | retirer les lignes ajoutées à `infra/docker-compose.yml` puis `docker compose up -d --no-deps ia-service telemetry-service` |
| IA arrêtée | `docker start ps-ia` |

Ce qui **reste** (par conception) : l'équipement inventorié et l'historique des pièces de TN-TUN-002 (Réseau), les interventions terminées ou annulées, le compte `tech.recette`, les alertes et les pannes de démonstration dans les rapports du jour.

## Annexe B — Synthèse des résultats

| Test | Sujet | Résultat |
|---|---|---|
| 6 | Recommandation de remplacement → pose → suivi résolu | ☐ OK ☐ KO |
| 7 | Planificateur de tournées | ☐ OK ☐ KO |
| 8 | Fiche Porteur : prédiction et maintenance | ☐ OK ☐ KO |
| 9 | Page IA : évaluation séparée, refus d'un second entraînement | ☐ OK ☐ KO |
| 10 | IA arrêtée : « Prédiction indisponible » puis résolue | ☐ OK ☐ KO |
| 11 | « Mes écrans » : personnes en entier | ☐ OK ☐ KO |
| 12 | Cartes sans bande grise | ☐ OK ☐ KO |
| 13 | Pannes groupées : ville, type, sévérité, durée, expiration, restauration, plafond | ☐ OK ☐ KO |
| 14 | Pannes simulées invisibles pour un responsable de filiale | ☐ OK ☐ KO |
| 15 | Page Utilisateurs : liste, création, désactivation, connexion refusée | ☐ OK ☐ KO |
| 16 | Incidents, SLA et escalade : regroupement, compteurs, rappel et escalades (notification et e-mail), intervention, résolution, réouverture, périmètres, indicateurs | ☐ OK ☐ KO |
| 17 | Campagnes d'affichage TPUB : annonceur, conflit, diffusion, interruption, résultats, PDF, rôles | ☐ OK ☐ KO |

Date : ____ / ____ / ________ — Testeur : ______________________ — Remarques générales : _______________________________________________
