package tn.tukhnanutha.simulateur.modele;

import java.time.Instant;
import java.util.Optional;
import java.util.Random;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import tn.tukhnanutha.simulateur.mqtt.SeveritePanne;

/**
 * Jumeau numérique simplifié d'un Porteur.
 * Classe sans dépendance à Spring : toute la physique de simulation est ici
 * et peut être testée unitairement.
 */
public class PorteurVirtuel {

    private static final double CONSOMMATION_BASE_W = 20;      // routeur, capteurs, contrôleur
    private static final double CONSOMMATION_PAR_UTILISATEUR_W = 0.4;
    private static final double FACTEUR_ECRAN_NUIT = 0.4;      // luminosité réduite la nuit
    private static final double SEUIL_MODE_SURVIE_PCT = 10;    // écran coupé sous ce niveau
    /** Panne batterie forcée (démonstration) : la charge tombe aussitôt à ce niveau pour un effet visible. */
    static final double BATTERIE_APRES_PANNE_FORCEE_PCT = 15;
    /** Mode économie (commande à distance) : écran à 40 % de luminosité, consommation de base réduite de 20 %. */
    static final double LUMINOSITE_MODE_ECONOMIE = 0.4;
    static final double FACTEUR_BASE_MODE_ECONOMIE = 0.8;
    static final String CONTENU_PAR_DEFAUT = "campagne-standard";
    /** Charge du module batterie neuf posé par le technicien. */
    static final double BATTERIE_APRES_REMPLACEMENT_PCT = 80;
    /** Dégradation lente (démonstration BF8) : vitesse de progression, de 0 à 1 en un peu moins de 7 h simulées. */
    static final double VITESSE_DEGRADATION_PAR_HEURE = 0.15;
    /** À dégradation complète : seuls 15 % de la production sont stockés et la consommation mesurée augmente de 80 %. */
    static final double PERTE_STOCKAGE_MAX = 0.85;
    static final double SURCONSOMMATION_MAX = 0.8;
    /** Sous ce niveau, le simulateur considère qu'une panne d'énergie a lieu (même seuil que la règle « Batterie faible »). */
    public static final double SEUIL_BATTERIE_FAIBLE_PCT = 20;
    /** Pas d'intégration de l'énergie : un pas plus long est découpé pour suivre la courbe solaire. */
    private static final double PAS_INTEGRATION_MAX_S = 300;
    /** Pas de référence pour les marches aléatoires (météo), calibrées sur 5 minutes simulées. */
    private static final double PAS_REFERENCE_S = 300;
    /** Temps de réponse de l'affluence Wi-Fi : environ 30 % de l'écart rattrapé en 5 minutes. */
    private static final double CONSTANTE_TEMPS_AFFLUENCE_S = 840;

    private final String code;
    private final TypePorteur type;
    private String ville;
    private double latitude;
    private double longitude;

    private double energieWh;
    private double nebulosite;      // 0 = ciel clair, 0.8 = très couvert
    private double ventKmh;
    private double utilisateurs;
    private final EnumSet<Panne> pannes = EnumSet.noneOf(Panne.class);
    private final EnumSet<Panne> pannesPermanentes = EnumSet.noneOf(Panne.class);
    /** Charge maximale pendant une panne BATTERIE (sans plafond pour une panne aléatoire). */
    private double plafondPanneBatterieWh = Double.MAX_VALUE;
    private final Map<Panne, Integer> dureesPannes = new EnumMap<>(Panne.class);
    private SeveritePanne severiteBatterie = SeveritePanne.CRITIQUE;
    private SeveritePanne severiteReseau = SeveritePanne.CRITIQUE;
    /** Démonstration : la prochaine commande reçue échoue. */
    private boolean echecProchaineCommande;
    private boolean modeEconomie;
    private String contenuEcran;
    /** Dégradation lente de la batterie (démonstration BF8) : 0 = aucune, 1 = complète ; dure jusqu'à une réparation. */
    private boolean degradationEnCours;
    private double degradation;
    private int dureeDegradationTicks;
    private SeveritePanne severiteDegradation = SeveritePanne.MOYENNE;

    public PorteurVirtuel(String code, TypePorteur type, String ville,
                          double latitude, double longitude, double batterieInitialePct, Random r) {
        this.code = code;
        this.type = type;
        this.ville = ville;
        this.latitude = latitude;
        this.longitude = longitude;
        this.energieWh = type.capaciteBatterieWh() * borner(batterieInitialePct, 0, 100) / 100.0;
        this.nebulosite = r.nextDouble() * 0.4;
        this.ventKmh = 5 + r.nextDouble() * 25;
        this.utilisateurs = r.nextInt(10);
        this.contenuEcran = type.avecEcran() ? CONTENU_PAR_DEFAUT : null;
    }

    /**
     * Fait avancer la simulation d'un pas.
     *
     * @param dtSecondes        durée simulée du pas, en secondes
     * @param maintenant        horodatage à mettre dans le message
     * @param heureDecimale     heure simulée de la journée, entre 0 et 24
     * @param r                 générateur aléatoire (injecté pour des tests reproductibles)
     * @param probabilitePanne  probabilité qu'une panne démarre pendant ce pas
     * @return la télémétrie à publier, ou vide si le Porteur est injoignable (panne réseau)
     */
    public Optional<Telemetrie> avancer(double dtSecondes, Instant maintenant, double heureDecimale,
                                        Random r, double probabilitePanne) {
        gererPannes(r, probabilitePanne);
        faireEvoluerMeteo(dtSecondes, r);
        if (degradationEnCours) {
            double vitesse = switch (severiteDegradation) { case LEGERE -> 0.05; case MOYENNE -> VITESSE_DEGRADATION_PAR_HEURE; case CRITIQUE -> 0.35; };
            degradation = Math.min(1, degradation + vitesse * dtSecondes / 3600.0);
        }

        double cibleUtilisateurs = facteurAffluence() * (3 + 45 * activiteHumaine(heureDecimale));
        double rattrapage = 1 - Math.exp(-dtSecondes / CONSTANTE_TEMPS_AFFLUENCE_S);
        utilisateurs = Math.max(0, utilisateurs + (cibleUtilisateurs - utilisateurs) * rattrapage + r.nextGaussian() * 2);
        int nbUtilisateurs = (int) Math.round(utilisateurs);

        // Avec une forte accélération un pas peut couvrir plus de 20 minutes simulées :
        // on intègre le bilan énergétique par sous-pas pour suivre le lever et le coucher du soleil.
        int nbSousPas = Math.max(1, (int) Math.ceil(dtSecondes / PAS_INTEGRATION_MAX_S));
        double dtSousPas = dtSecondes / nbSousPas;
        double heureDebut = heureDecimale - dtSecondes / 3600.0;
        double eolienW = Math.min(250, 0.002 * Math.pow(ventKmh, 3));
        double solaireW = 0;
        double consommationW = 0;
        boolean ecranActif = false;
        for (int i = 1; i <= nbSousPas; i++) {
            double heure = ((heureDebut + i * dtSousPas / 3600.0) % 24 + 24) % 24;
            double jour = facteurJour(heure);
            solaireW = type.puissanceSolaireCreteW() * jour * (1 - nebulosite);
            ecranActif = ecranAllume();
            consommationW = consommation(nbUtilisateurs, ecranActif, jour);
            // Batterie en panne (cellule défectueuse) : la production n'est plus stockée, la charge ne fait que baisser.
            double perteBatterie = facteurPanneBatterie();
            double productionStockeeW = (solaireW + eolienW) * (1 - perteBatterie)
                    * (1 - PERTE_STOCKAGE_MAX * degradation);
            double bilanWh = (productionStockeeW - consommationW) * dtSousPas / 3600.0;
            energieWh = borner(energieWh + bilanWh, 0, type.capaciteBatterieWh());
            // Panne batterie forcée : la charge ne remonte pas au-dessus du niveau imposé tant que la panne dure
            // (sinon soleil et accélération la rechargent et les alertes se résolvent en une minute).
            if (pannes.contains(Panne.BATTERIE)) {
                energieWh = Math.min(energieWh, plafondPanneBatterieWh);
            }
        }
        double jour = facteurJour(heureDecimale);

        double debitMbps = Math.max(2, 100 - nbUtilisateurs * 1.2 + r.nextGaussian() * 5);
        double temperatureC = 14 + 12 * jour + r.nextGaussian();
        double humiditePct = borner(75 - 30 * jour + r.nextGaussian() * 3, 10, 100);
        if (pannes.contains(Panne.RESEAU)) {
            if (severiteReseau == SeveritePanne.CRITIQUE) {
                terminerCyclePannes();
                return Optional.empty();
            }
            debitMbps *= severiteReseau == SeveritePanne.MOYENNE ? 0.12 : 0.45;
        }
        if (pannes.contains(Panne.CAPTEURS_METEO)) {
            temperatureC = -99; // valeur sentinelle clairement anormale pour la démonstration
            humiditePct = 0;
            ventKmh = 0;
        }
        Optional<Telemetrie> resultat = Optional.of(new Telemetrie(
                code, type.name(), ville, latitude, longitude, maintenant, formaterHeure(heureDecimale),
                arrondir(batteriePct()), arrondir(solaireW), arrondir(eolienW), arrondir(consommationW),
                nbUtilisateurs, arrondir(debitMbps), ecranActif,
                arrondir(temperatureC), arrondir(humiditePct), arrondir(ventKmh), modeEconomie, contenuEcran,
                pannesSimulees()));
        terminerCyclePannes();
        return resultat;
    }

    /** Nouvelle position après un déplacement enregistré dans le service Parc. */
    public void deplacer(String nouvelleVille, double nouvelleLatitude, double nouvelleLongitude) {
        this.ville = nouvelleVille;
        this.latitude = nouvelleLatitude;
        this.longitude = nouvelleLongitude;
    }

    /**
     * Force une panne pendant dureeTicks envois (démonstrations, topic « simulateur/pannes »), ou répare avec AUCUNE.
     * Une panne BATTERIE fait aussi chuter la charge à 15 % (sans la remonter si elle est déjà plus basse) et dure
     * jusqu'à une intervention sur site (reparerSurSite) : une commande à distance ne la répare pas.
     */
    public void forcerPanne(Panne nouvellePanne, int dureeTicks) {
        forcerPanne(nouvellePanne, dureeTicks, SeveritePanne.CRITIQUE);
        if (nouvellePanne == Panne.BATTERIE) pannesPermanentes.add(nouvellePanne);
    }

    /** Ajoute ou renouvelle une panne sans retirer les autres, afin de permettre les combinaisons. */
    public void forcerPanne(Panne nouvellePanne, int dureeTicks, SeveritePanne severite) {
        if (nouvellePanne == Panne.AUCUNE) {
            restaurer();
            return;
        }
        pannes.add(nouvellePanne);
        if (dureeTicks > 0) dureesPannes.put(nouvellePanne, dureeTicks);
        else dureesPannes.remove(nouvellePanne);
        if (nouvellePanne == Panne.BATTERIE) {
            severiteBatterie = severite;
            double charge = switch (severite) {
                case LEGERE -> 70;
                case MOYENNE -> 40;
                case CRITIQUE -> BATTERIE_APRES_PANNE_FORCEE_PCT;
            };
            energieWh = Math.min(energieWh, type.capaciteBatterieWh() * charge / 100.0);
            plafondPanneBatterieWh = energieWh;
        } else if (nouvellePanne == Panne.RESEAU) {
            severiteReseau = severite;
        }
    }

    /**
     * Démonstration BF8 : la batterie se dégrade progressivement (stockage de moins en moins efficace, surconsommation),
     * la charge baisse lentement jusqu'à la batterie faible. Seule une réparation (intervention ou AUCUNE) l'arrête.
     */
    public void forcerDegradation() {
        forcerDegradation(SeveritePanne.MOYENNE, 0);
    }

    public void forcerDegradation(SeveritePanne severite, int dureeTicks) {
        degradationEnCours = true;
        degradation = 0;
        dureeDegradationTicks = Math.max(0, dureeTicks);
        severiteDegradation = severite;
    }

    private void arreterDegradation() {
        degradationEnCours = false;
        degradation = 0;
        dureeDegradationTicks = 0;
    }

    /** Restaure l'état simulé sans toucher aux interventions ni aux données historiques. */
    public void restaurer() {
        effacerPannes();
        energieWh = type.capaciteBatterieWh() * 0.8;
    }

    private void effacerPannes() {
        pannes.clear();
        pannesPermanentes.clear();
        plafondPanneBatterieWh = Double.MAX_VALUE;
        dureesPannes.clear();
        arreterDegradation();
        echecProchaineCommande = false;
    }

    private void terminerCyclePannes() {
        dureesPannes.replaceAll((p, restant) -> pannesPermanentes.contains(p) ? restant : restant - 1);
        dureesPannes.entrySet().removeIf(e -> {
            if (e.getValue() <= 0) {
                pannes.remove(e.getKey());
                return true;
            }
            return false;
        });
        if (degradationEnCours && dureeDegradationTicks > 0 && --dureeDegradationTicks <= 0) {
            arreterDegradation();
        }
    }

    private double facteurPanneBatterie() {
        if (!pannes.contains(Panne.BATTERIE)) return 0;
        return switch (severiteBatterie) { case LEGERE -> 0.35; case MOYENNE -> 0.7; case CRITIQUE -> 1; };
    }

    public boolean degradationEnCours() {
        return degradationEnCours;
    }

    /**
     * Pannes en cours, telles que le simulateur les connaît (étiquettes de l'IA, BF8) : la panne (BATTERIE, ECRAN,
     * RESEAU), DEGRADATION_BATTERIE et BATTERIE_FAIBLE (charge sous 20 % : panne d'énergie).
     */
    public java.util.Set<String> pannesEnCours() {
        java.util.Set<String> pannes = new java.util.TreeSet<>();
        this.pannes.stream().map(Enum::name).forEach(pannes::add);
        if (degradationEnCours) {
            pannes.add("DEGRADATION_BATTERIE");
        }
        if (batteriePct() < SEUIL_BATTERIE_FAIBLE_PCT) {
            pannes.add("BATTERIE_FAIBLE");
        }
        return pannes;
    }

    /** État explicite des pannes injectées à recopier dans chaque mesure envoyée. */
    public java.util.Set<String> pannesSimulees() {
        java.util.Set<String> resultat = new java.util.TreeSet<>();
        this.pannes.stream().map(Enum::name).forEach(resultat::add);
        if (degradationEnCours) resultat.add("DEGRADATION_BATTERIE");
        return resultat;
    }

    public double batteriePct() {
        return energieWh / type.capaciteBatterieWh() * 100.0;
    }

    public String code() { return code; }
    public TypePorteur type() { return type; }
    public String ville() { return ville; }
    public double latitude() { return latitude; }
    public double longitude() { return longitude; }
    public Panne panne() {
        return this.pannes.contains(Panne.BATTERIE) ? Panne.BATTERIE
                : this.pannes.contains(Panne.ECRAN) ? Panne.ECRAN
                : this.pannes.contains(Panne.RESEAU) ? Panne.RESEAU
                : this.pannes.contains(Panne.CAPTEURS_METEO) ? Panne.CAPTEURS_METEO : Panne.AUCUNE;
    }
    public boolean pannePermanente() { return pannesPermanentes.contains(Panne.BATTERIE); }
    public boolean estInjoignable() { return pannes.contains(Panne.RESEAU) && severiteReseau == SeveritePanne.CRITIQUE; }

    /**
     * Fin d'une intervention (BF7) : le technicien a remis le Porteur en état. Après une panne BATTERIE,
     * le module est remplacé (charge à 80 %).
     *
     * @return ce qui a été fait, pour le journal
     */
    public String reparerSurSite() {
        Panne avant = panne();
        boolean degradee = degradationEnCours;
        effacerPannes();
        if (avant == Panne.BATTERIE || degradee) {
            energieWh = type.capaciteBatterieWh() * BATTERIE_APRES_REMPLACEMENT_PCT / 100.0;
            return "batterie remplacée (" + Math.round(BATTERIE_APRES_REMPLACEMENT_PCT) + " %)";
        }
        return avant == Panne.AUCUNE ? "aucune panne en cours" : "panne " + avant + " réparée";
    }

    /**
     * Intervention sur le domaine ENERGIE : ne traite que la batterie (panne BATTERIE ou dégradation en cours),
     * remplacée et remise à 80 % ; les autres pannes (écran, réseau, capteurs) ne sont pas touchées.
     */
    public String reparerBatterieSurSite() {
        boolean panneBatterie = pannes.contains(Panne.BATTERIE);
        if (!panneBatterie && !degradationEnCours) {
            return "aucune panne de batterie en cours";
        }
        pannes.remove(Panne.BATTERIE);
        pannesPermanentes.remove(Panne.BATTERIE);
        dureesPannes.remove(Panne.BATTERIE);
        plafondPanneBatterieWh = Double.MAX_VALUE;
        arreterDegradation();
        energieWh = type.capaciteBatterieWh() * BATTERIE_APRES_REMPLACEMENT_PCT / 100.0;
        return "batterie remplacée (" + Math.round(BATTERIE_APRES_REMPLACEMENT_PCT) + " %)";
    }

    /** Démonstration : la prochaine commande à distance échouera. */
    public void forcerEchecProchaineCommande() {
        echecProchaineCommande = true;
    }

    /** @return true (une seule fois) si un échec a été forcé */
    public boolean consommerEchecForce() {
        boolean echec = echecProchaineCommande;
        echecProchaineCommande = false;
        return echec;
    }
    public boolean modeEconomie() { return modeEconomie; }
    public String contenuEcran() { return contenuEcran; }

    /**
     * Commande REDEMARRER_COEUR, appliquée à la fin du redémarrage.
     *
     * @return ce qui a été fait, pour le message d'accusé
     */
    public String redemarrer(CoeurPorteur coeur) {
        if (pannes.contains(Panne.BATTERIE) && severiteBatterie == SeveritePanne.CRITIQUE) {
            throw new IllegalStateException("Redémarrage sans effet : batterie défectueuse, intervention sur site nécessaire");
        }
        return switch (coeur) {
            case ECRAN -> {
                if (!type.avecEcran()) {
                    throw new IllegalStateException("Le type " + type + " n'a pas d'écran");
                }
                if (pannes.contains(Panne.ECRAN)) {
                    pannes.remove(Panne.ECRAN);
                    dureesPannes.remove(Panne.ECRAN);
                    yield "Écran redémarré : panne réparée";
                }
                yield "Écran redémarré";
            }
            case ROUTEUR -> {
                utilisateurs = 0; // les sessions Wi-Fi sont coupées, les utilisateurs se reconnectent ensuite
                yield "Routeur redémarré : sessions Wi-Fi réinitialisées";
            }
            case CAPTEURS -> "Capteurs redémarrés";
        };
    }

    /** Commande MODE_ECONOMIE. */
    public void activerModeEconomie(boolean actif) {
        this.modeEconomie = actif;
    }

    /** Commande CHANGER_CONTENU_ECRAN. */
    public void changerContenuEcran(String contenu) {
        if (!type.avecEcran()) {
            throw new IllegalStateException("Le type " + type + " n'a pas d'écran");
        }
        this.contenuEcran = contenu;
    }

    private void gererPannes(Random r, double probabilitePanne) {
        if (!pannes.isEmpty()) {
            return;
        }
        if (r.nextDouble() < probabilitePanne) {
            Panne[] candidates = type.avecEcran()
                    ? new Panne[]{Panne.BATTERIE, Panne.ECRAN, Panne.RESEAU}
                    : new Panne[]{Panne.BATTERIE, Panne.RESEAU};
            Panne panneAleatoire = candidates[r.nextInt(candidates.length)];
            pannes.add(panneAleatoire);
            plafondPanneBatterieWh = Double.MAX_VALUE;
            dureesPannes.put(panneAleatoire, 8 + r.nextInt(17));
        }
    }

    /** Marche aléatoire : l'écart-type croît comme la racine de la durée, quel que soit le pas. */
    private void faireEvoluerMeteo(double dtSecondes, Random r) {
        double echelle = Math.sqrt(dtSecondes / PAS_REFERENCE_S);
        nebulosite = borner(nebulosite + r.nextGaussian() * 0.05 * echelle, 0, 0.8);
        ventKmh = borner(ventKmh + r.nextGaussian() * 3 * echelle, 0, 70);
    }

    private double consommation(int nbUtilisateurs, boolean ecranActif, double jour) {
        double consommationW = (CONSOMMATION_BASE_W + nbUtilisateurs * CONSOMMATION_PAR_UTILISATEUR_W)
                * (modeEconomie ? FACTEUR_BASE_MODE_ECONOMIE : 1);
        if (ecranActif) {
            double luminosite = jour > 0 ? 1 : FACTEUR_ECRAN_NUIT;
            if (modeEconomie) {
                luminosite = Math.min(luminosite, LUMINOSITE_MODE_ECONOMIE);
            }
            consommationW += type.consommationEcranW() * luminosite;
        }
        if (pannes.contains(Panne.BATTERIE)) {
            consommationW *= switch (severiteBatterie) { case LEGERE -> 1.15; case MOYENNE -> 1.5; case CRITIQUE -> 2; };
        }
        consommationW *= 1 + SURCONSOMMATION_MAX * degradation;
        return consommationW;
    }

    private boolean ecranAllume() {
        return type.avecEcran() && !pannes.contains(Panne.ECRAN) && batteriePct() > SEUIL_MODE_SURVIE_PCT;
    }

    private double facteurAffluence() {
        return switch (type) {
            case A -> 1.4;
            case B -> 1.0;
            case C -> 0.8;
            case D -> 0.3;
        };
    }

    /** Ensoleillement relatif : 0 la nuit, 1 à midi. */
    static double facteurJour(double heure) {
        if (heure < 6 || heure > 18) {
            return 0;
        }
        return Math.sin(Math.PI * (heure - 6) / 12);
    }

    /** Fréquentation relative de l'espace public : faible la nuit, forte en journée et en soirée. */
    static double activiteHumaine(double heure) {
        if (heure < 7 || heure > 23) {
            return 0.05;
        }
        return 0.3 + 0.7 * Math.sin(Math.PI * (heure - 7) / 16);
    }

    /** Heure décimale (14.5) au format HH:mm (14:30). */
    public static String formaterHeure(double heureDecimale) {
        int minutes = (int) Math.floor(((heureDecimale % 24 + 24) % 24) * 60) % (24 * 60);
        return "%02d:%02d".formatted(minutes / 60, minutes % 60);
    }

    private static double borner(double valeur, double min, double max) {
        return Math.max(min, Math.min(max, valeur));
    }

    private static double arrondir(double valeur) {
        return Math.round(valeur * 10) / 10.0;
    }
}
