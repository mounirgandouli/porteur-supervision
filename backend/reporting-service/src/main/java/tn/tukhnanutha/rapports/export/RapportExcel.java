package tn.tukhnanutha.rapports.export;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.rapports.RapportsProperties;
import tn.tukhnanutha.rapports.domaine.CalculAlertes;
import tn.tukhnanutha.rapports.domaine.CalculAudience;
import tn.tukhnanutha.rapports.domaine.CalculCommandes;
import tn.tukhnanutha.rapports.domaine.CalculEnergie;
import tn.tukhnanutha.rapports.domaine.CalculInterventions;
import tn.tukhnanutha.rapports.domaine.CalculIncidents;
import tn.tukhnanutha.rapports.domaine.CalculPredictions;
import tn.tukhnanutha.rapports.dto.IndicateursDto;
import tn.tukhnanutha.rapports.dto.IndicateursDto.DisponibiliteDto;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Rapport Excel : une feuille « Synthèse », puis une feuille par indicateur visible (valeurs numériques). */
@Component
public class RapportExcel {

    static final String SYNTHESE = "Synthèse";
    static final String DISPONIBILITE = "Disponibilité";
    static final String ENERGIE = "Énergie";
    static final String ALERTES = "Alertes";
    static final String COMMANDES = "Commandes";
    static final String INTERVENTIONS = "Interventions";
    static final String AUDIENCE = "Audience";
    static final String PREDICTIONS = "IA prédictive";
    static final String INCIDENTS = "Incidents et SLA";

    private final RapportsProperties proprietes;

    public RapportExcel(RapportsProperties proprietes) {
        this.proprietes = proprietes;
    }

    public byte[] generer(IndicateursDto d) {
        try (XSSFWorkbook classeur = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Feuilles f = new Feuilles(classeur);
            synthese(f, d);
            if (d.disponibilite() != null) {
                disponibilite(f, d.disponibilite());
            }
            if (d.energie() != null) {
                energie(f, d.energie());
            }
            if (d.alertes() != null) {
                alertes(f, d.alertes());
            }
            if (d.commandes() != null) {
                commandes(f, d.commandes());
            }
            if (d.interventions() != null) {
                interventions(f, d.interventions());
            }
            if (d.audience() != null) {
                audience(f, d.audience());
            }
            if (d.predictions() != null) {
                predictions(f, d.predictions());
            }
            if (d.incidents() != null) {
                incidents(f, d.incidents());
            }
            for (int i = 0; i < classeur.getNumberOfSheets(); i++) {
                for (int c = 0; c < 7; c++) {
                    classeur.getSheetAt(i).setColumnWidth(c, c == 0 ? 36 * 256 : 18 * 256);
                }
            }
            classeur.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void synthese(Feuilles f, IndicateursDto d) {
        Sheet s = f.feuille(SYNTHESE);
        f.titre(s, Libelles.TITRE);
        f.texte(s, "Période", d.periode().libelle());
        f.texte(s, "Filtres", Libelles.filtres(d));
        f.texte(s, "Périmètre", d.filiale() == null ? "Tout le parc" : "Filiale " + d.filiale());
        f.texte(s, "Généré le", Libelles.genereLe(d, proprietes.fuseau()));
        f.vide(s);
        f.entetes(s, "Indicateur", "Valeur");
        if (d.disponibilite() != null) {
            f.valeur(s, "Disponibilité EN_SERVICE (%)", d.disponibilite().tauxEnService());
            f.valeur(s, "Disponibilité réseau (%)", d.disponibilite().tauxReseau());
            f.valeur(s, "Disponibilité des écrans (%)", d.disponibilite().tauxEcrans());
        }
        if (d.energie() != null) {
            f.valeur(s, "Production (kWh)", d.energie().productionKwh());
            f.valeur(s, "Consommation (kWh)", d.energie().consommationKwh());
            f.valeur(s, "Bilan (kWh)", d.energie().bilanKwh());
        }
        if (d.alertes() != null) {
            f.valeur(s, "Alertes ouvertes", (double) d.alertes().total());
            f.valeur(s, "Délai moyen d'acquittement (min)", d.alertes().delaiMoyenAcquittementMin());
            f.valeur(s, "Délai moyen de résolution (min)", d.alertes().delaiMoyenResolutionMin());
        }
        if (d.commandes() != null) {
            f.valeur(s, "Taux de réussite des commandes (%)", d.commandes().tauxReussite());
        }
        if (d.interventions() != null) {
            f.valeur(s, "Interventions créées", (double) d.interventions().total());
            f.valeur(s, "Délai moyen de résolution des interventions (h)", d.interventions().delaiMoyenResolutionH());
        }
        if (d.audience() != null) {
            f.valeur(s, "Utilisateurs Wi-Fi simultanés (moyenne)", d.audience().moyenneSimultanee());
        }
        if (d.predictions() != null) {
            f.valeur(s, "Pannes anticipées par l'IA", (double) d.predictions().anticipees());
            f.valeur(s, "Pannes anticipées (%)", d.predictions().tauxAnticipation());
            f.valeur(s, "Temps gagné moyen avant la panne (s)", d.predictions().gainMoyenSecondes());
        }
    }

    private void incidents(Feuilles f, CalculIncidents.Resultat r) {
        Sheet s = f.feuille(INCIDENTS);
        f.texte(s, "Synthèse", r.synthese());
        CalculIncidents.Ligne g = r.global();
        f.valeur(s, "Incidents", (double) g.total());
        f.valeur(s, "SLA d'acquittement respecté (%)", g.tauxAcquittement());
        f.valeur(s, "SLA de résolution respecté (%)", g.tauxResolution());
        f.valeur(s, "Délai moyen d'acquittement (min)", g.delaiMoyenAcquittementMin());
        f.valeur(s, "Délai moyen de résolution (min)", g.delaiMoyenResolutionMin());
        f.valeur(s, "Escaladés niveau 1 ou plus", (double) g.escalades1());
        f.valeur(s, "Escaladés niveau 2", (double) g.escalades2());
        ligneSla(f, s, "Priorité", r.parPriorite(), true);
        if (!r.parFiliale().isEmpty()) {
            ligneSla(f, s, "Filiale", r.parFiliale(), false);
        }
        if (r.parTechnicien() != null && !r.parTechnicien().isEmpty()) {
            ligneSla(f, s, "Technicien", r.parTechnicien(), false);
        }
    }

    private void ligneSla(Feuilles f, Sheet s, String premiere, java.util.List<CalculIncidents.Ligne> lignes, boolean priorite) {
        f.vide(s);
        f.entetes(s, premiere, "Incidents", "Acquittement dans le délai (%)", "Résolution dans le délai (%)",
                "Délai moyen d'acquittement (min)", "Délai moyen de résolution (min)", "Escaladés niveau 1+", "Escaladés niveau 2");
        lignes.forEach(l -> f.ligne(s, new Object[]{priorite ? Libelles.priorite(l.cle()) : l.cle(), (double) l.total(),
                l.tauxAcquittement(), l.tauxResolution(), l.delaiMoyenAcquittementMin(), l.delaiMoyenResolutionMin(),
                (double) l.escalades1(), (double) l.escalades2()}));
    }

    private void predictions(Feuilles f, CalculPredictions.Resultat r) {
        Sheet s = f.feuille(PREDICTIONS);
        f.texte(s, "Synthèse", r.synthese());
        f.valeur(s, "Pannes sur la période", (double) r.pannes());
        f.valeur(s, "Pannes anticipées", (double) r.anticipees());
        f.valeur(s, "Pannes anticipées (%)", r.tauxAnticipation());
        f.valeur(s, "Temps gagné moyen (s)", r.gainMoyenSecondes());
        f.valeur(s, "Alertes préventives", (double) r.alertesPreventives());
        f.vide(s);
        f.entetes(s, "Porteur", "Ville", "Risque", "Autonomie prévue (h)", "Batterie (%)", "Explication");
        r.porteursARisque().forEach(p -> f.ligne(s, new Object[]{p.code(), p.ville(), (double) p.risque(),
                p.autonomieH(), p.batteriePct(), p.explication()}));
        f.vide(s);
        f.entetes(s, "Pannes anticipées", "Panne", "Temps gagné (s)");
        r.detail().forEach(p -> f.ligne(s, new Object[]{p.code(), p.metrique(), p.gainSecondes()}));
    }

    private void disponibilite(Feuilles f, DisponibiliteDto d) {
        Sheet s = f.feuille(DISPONIBILITE);
        f.entetes(s, "Porteur", "Ville", "Type", "EN_SERVICE (%)", "DÉGRADÉ (%)", "Réseau (%)", "Écrans (%)");
        d.parPorteur().forEach(p -> f.ligne(s, new Object[]{p.code(), p.ville(), p.type(), p.enService(), p.degrade(),
                p.reseau(), p.ecrans()}));
        f.vide(s);
        f.entetes(s, "Ville", "EN_SERVICE (%)", "Réseau (%)", "Écrans (%)");
        d.parVille().forEach(l -> f.ligne(s, new Object[]{l.libelle(), l.enService(), l.reseau(), l.ecrans()}));
        f.vide(s);
        f.entetes(s, "Tranche", "EN_SERVICE (%)", "Réseau (%)", "Écrans (%)");
        d.evolution().forEach(l -> f.ligne(s, new Object[]{l.libelle(), l.enService(), l.reseau(), l.ecrans()}));
    }

    private void energie(Feuilles f, CalculEnergie.Resultat e) {
        Sheet s = f.feuille(ENERGIE);
        f.entetes(s, "Indicateur", "kWh");
        f.valeur(s, "Production solaire", e.solaireKwh());
        f.valeur(s, "Production éolienne", e.eolienKwh());
        f.valeur(s, "Consommation", e.consommationKwh());
        f.valeur(s, "Bilan", e.bilanKwh());
        f.vide(s);
        f.entetes(s, "Tranche", "Solaire (kWh)", "Éolien (kWh)", "Consommation (kWh)");
        e.evolution().forEach(p -> f.ligne(s, new Object[]{p.libelle(), p.solaireKwh(), p.eolienKwh(), p.consommationKwh()}));
        f.vide(s);
        f.entetes(s, "Ville", "Production (kWh)", "Consommation (kWh)", "Bilan (kWh)");
        e.parVille().forEach(v -> f.ligne(s, new Object[]{v.ville(), v.productionKwh(), v.consommationKwh(), v.bilanKwh()}));
    }

    private void alertes(Feuilles f, CalculAlertes.Resultat a) {
        Sheet s = f.feuille(ALERTES);
        f.entetes(s, "Indicateur", "Valeur");
        f.valeur(s, "Alertes ouvertes", (double) a.total());
        f.valeur(s, "Délai moyen d'acquittement (min)", a.delaiMoyenAcquittementMin());
        f.valeur(s, "Délai moyen de résolution (min)", a.delaiMoyenResolutionMin());
        f.vide(s);
        f.entetes(s, "Sévérité", "Alertes");
        a.parSeverite().forEach((k, v) -> f.ligne(s, new Object[]{k, (double) v}));
        f.vide(s);
        f.entetes(s, "Filiale", "Alertes");
        a.parFiliale().forEach((k, v) -> f.ligne(s, new Object[]{k, (double) v}));
        f.vide(s);
        f.entetes(s, "Tranche", "Alertes ouvertes");
        a.evolution().forEach(p -> f.ligne(s, new Object[]{p.libelle(), p.valeur()}));
    }

    private void commandes(Feuilles f, CalculCommandes.Resultat c) {
        Sheet s = f.feuille(COMMANDES);
        f.entetes(s, "Type", "Total", "Exécutées", "Échouées", "Expirées", "En cours", "Réussite (%)");
        c.parType().forEach(p -> f.ligne(s, new Object[]{Libelles.COMMANDES.getOrDefault(p.type(), p.type()),
                (double) p.total(), (double) p.executees(), (double) p.echouees(), (double) p.expirees(),
                (double) p.enCours(), p.tauxReussite()}));
        f.ligne(s, new Object[]{"Toutes", (double) c.total(), null, null, null, null, c.tauxReussite()});
    }

    private void interventions(Feuilles f, CalculInterventions.Resultat i) {
        Sheet s = f.feuille(INTERVENTIONS);
        f.entetes(s, "Statut", "Interventions");
        i.parStatut().forEach((k, v) -> f.ligne(s, new Object[]{k, (double) v}));
        f.valeur(s, "Délai moyen de résolution (h)", i.delaiMoyenResolutionH());
        f.vide(s);
        f.entetes(s, "Technicien", "Interventions", "Terminées", "Délai moyen (h)");
        i.parTechnicien().forEach(p -> f.ligne(s, new Object[]{p.nom(), (double) p.total(), (double) p.terminees(),
                p.delaiMoyenResolutionH()}));
    }

    private void audience(Feuilles f, CalculAudience.Resultat a) {
        Sheet s = f.feuille(AUDIENCE);
        f.valeur(s, "Utilisateurs simultanés (moyenne)", a.moyenneSimultanee());
        f.vide(s);
        f.entetes(s, "Ville", "Utilisateurs simultanés");
        a.parVille().forEach(p -> f.ligne(s, new Object[]{p.libelle(), p.valeur()}));
        f.vide(s);
        f.entetes(s, "Heure (simulée)", "Utilisateurs simultanés");
        a.parHeure().forEach(p -> f.ligne(s, new Object[]{p.libelle(), p.valeur()}));
    }

    /** Écriture ligne à ligne, avec un style pour les titres et les en-têtes. */
    private static final class Feuilles {
        private final XSSFWorkbook classeur;
        private final CellStyle gras;
        private final CellStyle titre;

        Feuilles(XSSFWorkbook classeur) {
            this.classeur = classeur;
            Font f = classeur.createFont();
            f.setBold(true);
            gras = classeur.createCellStyle();
            gras.setFont(f);
            Font grand = classeur.createFont();
            grand.setBold(true);
            grand.setFontHeightInPoints((short) 14);
            titre = classeur.createCellStyle();
            titre.setFont(grand);
        }

        Sheet feuille(String nom) {
            return classeur.createSheet(nom);
        }

        private Row suivante(Sheet s) {
            return s.createRow(s.getPhysicalNumberOfRows() == 0 ? 0 : s.getLastRowNum() + 1);
        }

        void titre(Sheet s, String texte) {
            var c = suivante(s).createCell(0);
            c.setCellValue(texte);
            c.setCellStyle(titre);
        }

        void texte(Sheet s, String libelle, String valeur) {
            Row r = suivante(s);
            r.createCell(0).setCellValue(libelle);
            r.createCell(1).setCellValue(valeur);
        }

        void valeur(Sheet s, String libelle, Double valeur) {
            ligne(s, new Object[]{libelle, valeur});
        }

        void vide(Sheet s) {
            suivante(s);
        }

        void entetes(Sheet s, String... entetes) {
            Row r = suivante(s);
            for (int i = 0; i < entetes.length; i++) {
                var c = r.createCell(i);
                c.setCellValue(entetes[i]);
                c.setCellStyle(gras);
            }
        }

        /** Les nombres restent numériques (calculs possibles dans Excel) ; une valeur absente laisse la case vide. */
        void ligne(Sheet s, Object[] valeurs) {
            Row r = suivante(s);
            for (int i = 0; i < valeurs.length; i++) {
                if (valeurs[i] instanceof Number n) {
                    r.createCell(i).setCellValue(n.doubleValue());
                } else if (valeurs[i] != null) {
                    r.createCell(i).setCellValue(valeurs[i].toString());
                }
            }
        }
    }
}
