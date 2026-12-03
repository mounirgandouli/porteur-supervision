package tn.tukhnanutha.rapports.domaine.espaces;

import tn.tukhnanutha.rapports.domaine.CalculDisponibilite;
import tn.tukhnanutha.rapports.domaine.CalculDisponibilite.Durees;
import tn.tukhnanutha.rapports.domaine.Donnees.Audience;
import tn.tukhnanutha.rapports.domaine.Donnees.CommandeInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.Horaire;
import tn.tukhnanutha.rapports.domaine.Donnees.InterventionInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.Transition;
import tn.tukhnanutha.rapports.domaine.Filiale;
import tn.tukhnanutha.rapports.domaine.Periode;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Tout ce qu'un espace filiale utilise, déjà lu en base (sans Spring : les espaces se testent avec des données
 * construites à la main). « Précédent » = période de même durée juste avant.
 */
public record Contexte(
        Filiale filiale,
        Instant maintenant,
        ZoneId zone,
        Periode.Calculee periode,
        Instant debutPrecedent,
        List<EtatPorteur> porteurs,
        List<Horaire> horaires,
        List<Horaire> horairesPrecedents,
        List<Releve> releves,
        List<Releve> relevesPrecedents,
        List<Audience> audiences,
        Map<String, List<Transition>> statuts,
        Map<String, List<Transition>> parc,
        Map<String, Instant> premieresHeures,
        List<AlerteEspace> alertes,
        List<AlerteEspace> alertesPrecedentes,
        List<AlerteEspace> alertesActives,
        List<CommandeInfo> commandes,
        List<CommandeInfo> commandesPrecedentes,
        List<InterventionInfo> interventions,
        List<InterventionInfo> interventionsOuvertes,
        Reglages reglages
) {
    /** Sans nouvelles depuis ce délai, un Porteur est considéré injoignable (le service Télémétrie : 30 s). */
    static final Duration SILENCE_MAX = Duration.ofMinutes(2);

    /** Seuils, objectifs et constantes (copie sans Spring de RapportsProperties). */
    public record Reglages(double batterieFaiblePct, double debitFaibleMbps, Duration intervalleAttendu,
                           Map<String, Double> capacitesBatterieWh, double objectifEcransPct, double objectifConnectesPct,
                           double objectifDebitMbps, double objectifBatteriePct, double objectifBilanKwh,
                           double objectifCapteursPct, double objectifDonneesPct, double objectifAcquittementMin,
                           double objectifCommandesPct) {
    }

    /** État courant d'un Porteur (dernière mesure, statuts) et depuis quand un problème dure. */
    public record EtatPorteur(String code, String ville, String type, Double latitude, Double longitude,
                              String statutParc, String statutTechnique, Instant derniereMesure, Double batteriePct,
                              Double debitMbps, Integer utilisateurs, Boolean ecranActif, Boolean modeEconomie,
                              String contenuEcran, Double temperatureC, Double humiditePct, Double ventKmh,
                              Double productionW, Double consommationW, Instant ecranEteintDepuis,
                              Instant horsLigneDepuis, Instant batterieFaibleDepuis) {

        public boolean avecEcran() {
            return !"D".equals(type);
        }

        public boolean enService() {
            return statutParc == null || "EN_SERVICE".equals(statutParc);
        }

        public boolean enMaintenance() {
            return "EN_MAINTENANCE".equals(statutParc);
        }
    }

    /** Relevés horaires d'un Porteur (sommes) : débit, batterie, météo, écran, utilisateurs. */
    public record Releve(String code, Instant heure, long nbMesures, double sommeDebit, double sommeBatterie,
                         long mesuresBatterieFaible, double sommeTemperature, Double minTemperature,
                         Double maxTemperature, double sommeHumidite, double sommeVent, double maxVent,
                         int maxUtilisateurs, double ecranEteintSecondes, long mesuresModeEconomie) {
    }

    public record AlerteEspace(long id, String code, String metrique, String severite, String statut, Instant ouverteAt,
                               Instant acquitteeAt, Instant resolueAt) {

        public boolean active() {
            return "OUVERTE".equals(statut) || "ACQUITTEE".equals(statut);
        }
    }

    /** Porteurs suivis par l'espace : en service ou en maintenance (les retirés et planifiés n'apparaissent pas). */
    public List<EtatPorteur> suivis() {
        return porteurs.stream().filter(p -> p.enService() || p.enMaintenance())
                .sorted(Comparator.comparing(EtatPorteur::code)).toList();
    }

    public List<EtatPorteur> enService() {
        return suivis().stream().filter(EtatPorteur::enService).toList();
    }

    /** Hors ligne d'après le statut, ou silencieux depuis plus de 2 min. */
    public boolean injoignable(EtatPorteur p) {
        return "HORS_LIGNE".equals(p.statutTechnique()) || p.derniereMesure() == null
                || p.derniereMesure().isBefore(maintenant.minus(SILENCE_MAX));
    }

    /** Depuis quand le Porteur est injoignable (statut, sinon dernière mesure). */
    public Instant injoignableDepuis(EtatPorteur p) {
        return p.horsLigneDepuis() != null ? p.horsLigneDepuis() : p.derniereMesure();
    }

    public Optional<InterventionInfo> interventionOuverte(String code) {
        return interventionsOuvertes.stream().filter(i -> code.equals(i.code()))
                .min(Comparator.comparing(i -> "EN_COURS".equals(i.statut()) ? 0 : 1));
    }

    public Durees disponibilite(String code, Instant debut, Instant fin) {
        return CalculDisponibilite.calculer(statuts.getOrDefault(code, List.of()), parc.getOrDefault(code, List.of()),
                premieresHeures.get(code), debut, fin);
    }

    public Instant finPrecedente() {
        return periode.debut();
    }

    public List<Horaire> horairesDe(Set<String> codes, List<Horaire> source) {
        return source.stream().filter(h -> codes.contains(h.code())).toList();
    }

    public List<Releve> relevesDe(Set<String> codes, List<Releve> source) {
        return source.stream().filter(r -> codes.contains(r.code())).toList();
    }

    public String ville(String code) {
        return porteurs.stream().filter(p -> p.code().equals(code)).findFirst()
                .map(p -> p.ville() == null ? "?" : p.ville()).orElse("?");
    }
}
