package tn.tukhnanutha.rapports.export;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.jfree.data.category.DefaultCategoryDataset;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.rapports.RapportsProperties;
import tn.tukhnanutha.rapports.domaine.CalculAlertes;
import tn.tukhnanutha.rapports.domaine.CalculAudience;
import tn.tukhnanutha.rapports.domaine.CalculCommandes;
import tn.tukhnanutha.rapports.domaine.CalculEnergie;
import tn.tukhnanutha.rapports.domaine.CalculInterventions;
import tn.tukhnanutha.rapports.domaine.CalculIncidents;
import tn.tukhnanutha.rapports.domaine.CalculPredictions;
import tn.tukhnanutha.rapports.domaine.Section;
import tn.tukhnanutha.rapports.dto.IndicateursDto;
import tn.tukhnanutha.rapports.dto.IndicateursDto.DisponibiliteDto;
import tn.tukhnanutha.rapports.dto.IndicateursDto.Ligne;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static tn.tukhnanutha.rapports.export.Libelles.nombre;

/** Rapport PDF : titre, période, filtres, périmètre, puis pour chaque section visible ses KPI et ses graphiques. */
@Component
public class RapportPdf {

    private static final Font TITRE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18);
    private static final Font SECTION = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13, new Color(0x11, 0x18, 0x27));
    private static final Font TEXTE = FontFactory.getFont(FontFactory.HELVETICA, 10);
    private static final Font DISCRET = FontFactory.getFont(FontFactory.HELVETICA, 9, new Color(0x6B, 0x72, 0x80));
    private static final Font ENTETE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9);
    private static final Font CELLULE = FontFactory.getFont(FontFactory.HELVETICA, 9);

    private final RapportsProperties proprietes;

    public RapportPdf(RapportsProperties proprietes) {
        this.proprietes = proprietes;
    }

    public byte[] generer(IndicateursDto d) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
        try {
            PdfWriter.getInstance(doc, out);
            doc.addTitle(Libelles.TITRE);
            doc.open();
            doc.add(new Paragraph(Libelles.TITRE, TITRE));
            doc.add(new Paragraph("Période : " + d.periode().libelle(), TEXTE));
            doc.add(new Paragraph("Filtres : " + Libelles.filtres(d), TEXTE));
            if (d.filiale() != null) {
                doc.add(new Paragraph("Périmètre : filiale " + d.filiale(), TEXTE));
            }
            doc.add(new Paragraph("Généré le " + Libelles.genereLe(d, proprietes.fuseau()), DISCRET));

            if (d.disponibilite() != null) {
                disponibilite(doc, d);
            }
            if (d.energie() != null) {
                energie(doc, d.energie());
            }
            if (d.alertes() != null) {
                alertes(doc, d.alertes());
            }
            if (d.commandes() != null) {
                commandes(doc, d.commandes());
            }
            if (d.interventions() != null) {
                interventions(doc, d.interventions());
            }
            if (d.audience() != null) {
                audience(doc, d.audience());
            }
            if (d.predictions() != null) {
                predictions(doc, d.predictions());
            }
            if (d.incidents() != null) {
                incidents(doc, d.incidents());
            }
            if (d.sections().isEmpty()) {
                doc.add(new Paragraph("Aucun indicateur dans votre périmètre.", TEXTE));
            }
            doc.close();
        } catch (DocumentException | IOException e) {
            throw new IllegalStateException("Génération du rapport PDF impossible : " + e.getMessage(), e);
        }
        return out.toByteArray();
    }

    private void disponibilite(Document doc, IndicateursDto d) throws DocumentException, IOException {
        DisponibiliteDto dispo = d.disponibilite();
        titre(doc, d.sections().contains(Section.DISPONIBILITE) ? "Disponibilité du parc" : "Disponibilité");
        PdfPTable kpi = tableau(2, "Indicateur", "Valeur");
        if (dispo.tauxEnService() != null || d.sections().contains(Section.DISPONIBILITE)) {
            ligne(kpi, "Temps EN_SERVICE (hors maintenance)", nombre(dispo.tauxEnService(), "%"));
            ligne(kpi, "Temps DÉGRADÉ", nombre(dispo.tauxDegrade(), "%"));
        }
        if (dispo.tauxReseau() != null || d.sections().contains(Section.DISPONIBILITE_RESEAU)) {
            ligne(kpi, "Disponibilité réseau (hors HORS_LIGNE)", nombre(dispo.tauxReseau(), "%"));
        }
        if (dispo.tauxEcrans() != null || d.sections().contains(Section.DISPONIBILITE_ECRANS)) {
            ligne(kpi, "Disponibilité des écrans", nombre(dispo.tauxEcrans(), "%"));
        }
        doc.add(kpi);
        DefaultCategoryDataset parVille = Graphiques.donnees();
        for (Ligne l : dispo.parVille()) {
            ajouter(parVille, l.enService(), "EN_SERVICE", l.libelle());
            ajouter(parVille, l.reseau(), "Réseau", l.libelle());
            ajouter(parVille, l.ecrans(), "Écrans", l.libelle());
        }
        graphique(doc, Graphiques.barres("Disponibilité par ville", "%", parVille));
        DefaultCategoryDataset evolution = Graphiques.donnees();
        for (Ligne l : dispo.evolution()) {
            ajouter(evolution, l.enService(), "EN_SERVICE", l.libelle());
            ajouter(evolution, l.reseau(), "Réseau", l.libelle());
            ajouter(evolution, l.ecrans(), "Écrans", l.libelle());
        }
        graphique(doc, Graphiques.courbes("Évolution de la disponibilité", "%", evolution));
    }

    private void energie(Document doc, CalculEnergie.Resultat e) throws DocumentException, IOException {
        titre(doc, "Énergie");
        PdfPTable kpi = tableau(2, "Indicateur", "Valeur");
        ligne(kpi, "Production solaire", nombre(e.solaireKwh(), "kWh"));
        ligne(kpi, "Production éolienne", nombre(e.eolienKwh(), "kWh"));
        ligne(kpi, "Consommation", nombre(e.consommationKwh(), "kWh"));
        ligne(kpi, "Bilan (production - consommation)", nombre(e.bilanKwh(), "kWh"));
        doc.add(kpi);
        DefaultCategoryDataset evolution = Graphiques.donnees();
        for (var p : e.evolution()) {
            ajouter(evolution, p.solaireKwh(), "Solaire", p.libelle());
            ajouter(evolution, p.eolienKwh(), "Éolien", p.libelle());
            ajouter(evolution, p.consommationKwh(), "Consommation", p.libelle());
        }
        graphique(doc, Graphiques.courbes("Évolution de l'énergie", "kWh", evolution));
        PdfPTable villes = tableau(4, "Ville", "Production (kWh)", "Consommation (kWh)", "Bilan (kWh)");
        e.parVille().forEach(v -> ligne(villes, v.ville(), nombre(v.productionKwh(), ""), nombre(v.consommationKwh(), ""),
                nombre(v.bilanKwh(), "")));
        doc.add(villes);
    }

    private void alertes(Document doc, CalculAlertes.Resultat a) throws DocumentException, IOException {
        titre(doc, "Alertes");
        PdfPTable kpi = tableau(2, "Indicateur", "Valeur");
        ligne(kpi, "Alertes ouvertes sur la période", String.valueOf(a.total()));
        a.parSeverite().forEach((s, n) -> ligne(kpi, "Sévérité " + s, String.valueOf(n)));
        a.parFiliale().forEach((f, n) -> ligne(kpi, "Filiale " + f, String.valueOf(n)));
        ligne(kpi, "Délai moyen d'acquittement", nombre(a.delaiMoyenAcquittementMin(), "min"));
        ligne(kpi, "Délai moyen de résolution", nombre(a.delaiMoyenResolutionMin(), "min"));
        doc.add(kpi);
        DefaultCategoryDataset severites = Graphiques.donnees();
        a.parSeverite().forEach((s, n) -> severites.addValue(n, "Alertes", s));
        graphique(doc, Graphiques.barres("Alertes par sévérité", "alertes", severites));
        DefaultCategoryDataset evolution = Graphiques.donnees();
        a.evolution().forEach(p -> ajouter(evolution, p.valeur(), "Alertes ouvertes", p.libelle()));
        graphique(doc, Graphiques.courbes("Évolution des alertes", "alertes", evolution));
    }

    private void commandes(Document doc, CalculCommandes.Resultat c) throws DocumentException {
        titre(doc, "Commandes à distance");
        texte(doc, "Taux de réussite global : " + nombre(c.tauxReussite(), "%") + " (" + c.terminees()
                + " terminée(s) sur " + c.total() + ")");
        PdfPTable t = tableau(6, "Type", "Total", "Exécutées", "Échouées", "Expirées", "Réussite");
        c.parType().forEach(p -> ligne(t, Libelles.COMMANDES.getOrDefault(p.type(), p.type()), String.valueOf(p.total()),
                String.valueOf(p.executees()), String.valueOf(p.echouees()), String.valueOf(p.expirees()),
                nombre(p.tauxReussite(), "%")));
        doc.add(t);
    }

    private void interventions(Document doc, CalculInterventions.Resultat i) throws DocumentException {
        titre(doc, "Interventions");
        PdfPTable kpi = tableau(2, "Indicateur", "Valeur");
        ligne(kpi, "Interventions créées", String.valueOf(i.total()));
        i.parStatut().forEach((s, n) -> ligne(kpi, "Statut " + s, String.valueOf(n)));
        ligne(kpi, "Délai moyen de résolution", nombre(i.delaiMoyenResolutionH(), "h"));
        doc.add(kpi);
        PdfPTable t = tableau(4, "Technicien", "Interventions", "Terminées", "Délai moyen (h)");
        i.parTechnicien().forEach(p -> ligne(t, p.nom(), String.valueOf(p.total()), String.valueOf(p.terminees()),
                nombre(p.delaiMoyenResolutionH(), "")));
        doc.add(t);
    }

    private void audience(Document doc, CalculAudience.Resultat a) throws DocumentException, IOException {
        titre(doc, "Audience Wi-Fi");
        texte(doc, "Utilisateurs connectés simultanément, en moyenne : " + nombre(a.moyenneSimultanee(), ""));
        DefaultCategoryDataset villes = Graphiques.donnees();
        a.parVille().forEach(p -> ajouter(villes, p.valeur(), "Utilisateurs", p.libelle()));
        graphique(doc, Graphiques.barres("Audience par ville", "utilisateurs", villes));
        DefaultCategoryDataset heures = Graphiques.donnees();
        a.parHeure().forEach(p -> ajouter(heures, p.valeur(), "Utilisateurs", p.libelle()));
        graphique(doc, Graphiques.barres("Audience par heure de la journée (simulée)", "utilisateurs", heures));
    }

    private void incidents(Document doc, CalculIncidents.Resultat r) throws DocumentException {
        titre(doc, "Incidents et SLA");
        texte(doc, r.synthese());
        PdfPTable kpi = tableau(2, "Indicateur", "Valeur");
        CalculIncidents.Ligne g = r.global();
        ligne(kpi, "Incidents sur la période", String.valueOf(g.total()));
        ligne(kpi, "SLA d'acquittement respecté", nombre(g.tauxAcquittement(), "%"));
        ligne(kpi, "SLA de résolution respecté", nombre(g.tauxResolution(), "%"));
        ligne(kpi, "Délai moyen d'acquittement", nombre(g.delaiMoyenAcquittementMin(), "min"));
        ligne(kpi, "Délai moyen de résolution", nombre(g.delaiMoyenResolutionMin(), "min"));
        ligne(kpi, "Incidents escaladés (niveau 1 ou plus)", String.valueOf(g.escalades1()));
        ligne(kpi, "dont escaladés à la Direction (niveau 2)", String.valueOf(g.escalades2()));
        doc.add(kpi);
        tableauSla(doc, "Priorité", r.parPriorite());
        if (!r.parFiliale().isEmpty()) {
            tableauSla(doc, "Filiale", r.parFiliale());
        }
        if (r.parTechnicien() != null && !r.parTechnicien().isEmpty()) {
            tableauSla(doc, "Technicien", r.parTechnicien());
        }
    }

    private void tableauSla(Document doc, String premiere, java.util.List<CalculIncidents.Ligne> lignes) throws DocumentException {
        PdfPTable t = tableau(6, premiere, "Incidents", "Acquittement dans le délai", "Résolution dans le délai",
                "Délai moyen d'acquittement", "Escaladés");
        lignes.forEach(l -> ligne(t, "Priorité".equals(premiere) ? Libelles.priorite(l.cle()) : l.cle(),
                String.valueOf(l.total()), nombre(l.tauxAcquittement(), "%"), nombre(l.tauxResolution(), "%"),
                nombre(l.delaiMoyenAcquittementMin(), "min"), String.valueOf(l.escalades1())));
        doc.add(t);
    }

    private void predictions(Document doc, CalculPredictions.Resultat r) throws DocumentException {
        titre(doc, "IA prédictive");
        texte(doc, r.synthese());
        PdfPTable kpi = tableau(2, "Indicateur", "Valeur");
        ligne(kpi, "Pannes sur la période", String.valueOf(r.pannes()));
        ligne(kpi, "Pannes anticipées par l'IA", r.anticipees() + " (" + nombre(r.tauxAnticipation(), "%") + ")");
        ligne(kpi, "Temps gagné moyen avant la panne", r.gainMoyenTexte() == null ? "—" : r.gainMoyenTexte());
        ligne(kpi, "Alertes préventives émises", String.valueOf(r.alertesPreventives()));
        doc.add(kpi);
        PdfPTable t = tableau(4, "Porteur", "Risque", "Autonomie prévue", "Explication");
        r.porteursARisque().forEach(p -> ligne(t, p.code() + (p.ville() == null ? "" : " (" + p.ville() + ")"),
                p.risque() + "/100", nombre(p.autonomieH(), "h"), p.explication() == null ? "—" : p.explication()));
        doc.add(t);
    }

    private static void ajouter(DefaultCategoryDataset donnees, Double valeur, String serie, String categorie) {
        if (valeur != null) {
            donnees.addValue(valeur, serie, categorie);
        }
    }

    private static void titre(Document doc, String texte) throws DocumentException {
        Paragraph p = new Paragraph(texte, SECTION);
        p.setSpacingBefore(14);
        p.setSpacingAfter(6);
        doc.add(p);
    }

    /** Paragraphe suivi d'un espace : un tableau qui suit ne le chevauche pas. */
    private static void texte(Document doc, String contenu) throws DocumentException {
        Paragraph p = new Paragraph(contenu, TEXTE);
        p.setSpacingAfter(6);
        doc.add(p);
    }

    private static void graphique(Document doc, byte[] png) throws DocumentException, IOException {
        Image image = Image.getInstance(png);
        image.scaleToFit(PageSize.A4.getWidth() - 72, 230);
        image.setAlignment(Element.ALIGN_CENTER);
        doc.add(image);
    }

    private static PdfPTable tableau(int colonnes, String... entetes) {
        PdfPTable t = new PdfPTable(colonnes);
        t.setWidthPercentage(100);
        t.setSpacingAfter(8);
        for (String e : entetes) {
            PdfPCell c = new PdfPCell(new Phrase(e, ENTETE));
            c.setBackgroundColor(new Color(0xF3, 0xF4, 0xF6));
            t.addCell(c);
        }
        return t;
    }

    private static void ligne(PdfPTable t, String... valeurs) {
        for (String v : valeurs) {
            t.addCell(new PdfPCell(new Phrase(v, CELLULE)));
        }
    }
}
