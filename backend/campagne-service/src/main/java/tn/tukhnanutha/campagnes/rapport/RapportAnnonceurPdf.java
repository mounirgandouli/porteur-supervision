package tn.tukhnanutha.campagnes.rapport;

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
import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartUtils;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.plot.PlotOrientation;
import org.jfree.data.category.DefaultCategoryDataset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.campagnes.web.ResultatsDto;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Rapport PDF remis à l'annonceur : heures diffusées par ville et par écran, taux par rapport au prévu, audience
 * estimée (utilisateurs Wi-Fi pendant la diffusion) et interruptions. Généré à la demande, jamais stocké.
 */
@Component
public class RapportAnnonceurPdf {

    private static final Logger JOURNAL = LoggerFactory.getLogger(RapportAnnonceurPdf.class);
    private static final Font TITRE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18);
    private static final Font SECTION = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13, new Color(0x11, 0x18, 0x27));
    private static final Font TEXTE = FontFactory.getFont(FontFactory.HELVETICA, 10);
    private static final Font DISCRET = FontFactory.getFont(FontFactory.HELVETICA, 9, new Color(0x6B, 0x72, 0x80));
    private static final Font ENTETE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9);
    private static final Font CELLULE = FontFactory.getFont(FontFactory.HELVETICA, 9);
    private static final DateTimeFormatter DATE_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale.FRANCE);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.FRANCE);
    /** Au-delà, le tableau des interruptions est tronqué (le détail reste dans l'interface). */
    static final int INTERRUPTIONS_MAX = 300;

    public byte[] generer(ResultatsDto r, Instant genereLe, ZoneId fuseau) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
        try {
            PdfWriter.getInstance(doc, out);
            doc.addTitle("Rapport de diffusion - " + r.titre());
            doc.open();
            doc.add(new Paragraph("Rapport de diffusion", TITRE));
            doc.add(new Paragraph("Annonceur : " + r.annonceurNom(), TEXTE));
            doc.add(new Paragraph("Campagne : " + r.titre() + " (" + r.statutLibelle() + ")", TEXTE));
            doc.add(new Paragraph("Période : du " + r.dateDebut().format(DATE) + " au " + r.dateFin().format(DATE)
                    + " — établi le " + DATE_HEURE.format(genereLe.atZone(fuseau)) + " (" + fuseau + ")", TEXTE));
            doc.add(new Paragraph(r.noteHeures(), DISCRET));

            titre(doc, "Chiffres clés");
            PdfPTable cles = tableau(2, 3f, 2f);
            ligne(cles, "Heures prévues", nombre(r.heuresPrevues()) + " h");
            ligne(cles, "Heures diffusées", nombre(r.heuresDiffusees()) + " h");
            ligne(cles, "Taux de diffusion par rapport au prévu", nombre(r.tauxDiffusionPct()) + " %");
            ligne(cles, "Écrans ciblés", String.valueOf(r.ecrans().size()));
            ligne(cles, "Audience estimée (utilisateurs Wi-Fi moyens, tous écrans)", nombre(r.audienceEstimee()));
            ligne(cles, "Utilisateur·heures (Wi-Fi) pendant la diffusion", nombre(r.utilisateurHeures()));
            ligne(cles, "Interruptions enregistrées", String.valueOf(r.interruptions().size()));
            doc.add(cles);

            titre(doc, "Heures diffusées par ville");
            PdfPTable villes = tableau(6, 2.2f, 1f, 1.4f, 1.4f, 1.3f, 1.5f);
            entetes(villes, "Ville", "Écrans", "Heures prévues", "Heures diffusées", "Taux", "Audience estimée");
            for (var v : r.villes()) {
                cellules(villes, v.ville(), String.valueOf(v.ecrans()), nombre(v.heuresPrevues()),
                        nombre(v.heuresDiffusees()), nombre(v.tauxDiffusionPct()) + " %", nombre(v.audienceEstimee()));
            }
            doc.add(villes);
            ajouterGraphique(doc, r);

            titre(doc, "Heures diffusées par écran");
            PdfPTable ecrans = tableau(7, 1.8f, 1.5f, 0.8f, 1.2f, 1.2f, 1.1f, 1.2f);
            entetes(ecrans, "Écran", "Ville", "Type", "Heures prévues", "Heures diffusées", "Taux", "Interruptions");
            for (var e : r.ecrans()) {
                cellules(ecrans, e.code(), e.ville(), e.type(), nombre(e.heuresPrevues()), nombre(e.heuresDiffusees()),
                        nombre(e.tauxDiffusionPct()) + " %", String.valueOf(e.interruptions()));
            }
            doc.add(ecrans);

            titre(doc, "Audience estimée");
            doc.add(new Paragraph("Pour chaque écran, moyenne des utilisateurs connectés au Wi-Fi du Porteur pendant le "
                    + "temps où la campagne était réellement affichée ; l'audience de la campagne est la somme de ces "
                    + "moyennes. C'est une estimation par connexions Wi-Fi, pas un comptage de regards.", TEXTE));

            titre(doc, "Interruptions");
            if (r.interruptions().isEmpty()) {
                doc.add(new Paragraph("Aucune interruption enregistrée.", TEXTE));
            } else {
                PdfPTable t = tableau(6, 1.6f, 1.3f, 2.2f, 1.8f, 1.8f, 1.2f);
                entetes(t, "Écran", "Ville", "Cause", "Début", "Fin", "Durée");
                int n = 0;
                for (var i : r.interruptions()) {
                    if (n++ >= INTERRUPTIONS_MAX) {
                        break;
                    }
                    cellules(t, i.porteurCode(), i.ville(), i.causeLibelle(),
                            DATE_HEURE.format(i.debut().atZone(fuseau)),
                            i.fin() == null ? "en cours" : DATE_HEURE.format(i.fin().atZone(fuseau)),
                            i.dureeSimuleeMin() == null || i.dureeSimuleeMin() <= 0 ? "-"
                                    : nombre(i.dureeSimuleeMin()) + " min");
                }
                doc.add(t);
                if (r.interruptions().size() > INTERRUPTIONS_MAX) {
                    doc.add(new Paragraph("… " + (r.interruptions().size() - INTERRUPTIONS_MAX)
                            + " interruption(s) de plus, visibles dans l'interface.", DISCRET));
                }
                doc.add(new Paragraph("Durées en minutes de diffusion (heure simulée avec le simulateur).", DISCRET));
            }

            titre(doc, "Traçabilité");
            long envoyees = r.commandes().values().stream().mapToLong(Long::longValue).sum();
            long executees = r.commandes().getOrDefault("EXECUTEE", 0L);
            long echouees = r.commandes().getOrDefault("ECHOUEE", 0L) + r.commandes().getOrDefault("EXPIREE", 0L)
                    + r.commandes().getOrDefault("REFUSEE", 0L) + r.commandes().getOrDefault("INJOIGNABLE", 0L);
            doc.add(new Paragraph("Changements de contenu demandés aux écrans : " + envoyees + " (exécutés : " + executees
                    + ", en échec ou refusés : " + echouees + "). La diffusion est établie par la télémétrie des "
                    + "Porteurs (écran allumé, Porteur en service et contenu de la campagne affiché), pas par ces "
                    + "commandes.", TEXTE));
        } catch (DocumentException e) {
            throw new IllegalStateException("Génération du PDF impossible", e);
        } finally {
            doc.close();
        }
        return out.toByteArray();
    }

    /** Graphique heures prévues / diffusées par ville ; son absence (polices système) ne bloque pas le rapport. */
    private void ajouterGraphique(Document doc, ResultatsDto r) throws DocumentException {
        if (r.villes().isEmpty()) {
            return;
        }
        try {
            DefaultCategoryDataset donnees = new DefaultCategoryDataset();
            for (var v : r.villes()) {
                donnees.addValue(v.heuresPrevues(), "Prévues", v.ville());
                donnees.addValue(v.heuresDiffusees(), "Diffusées", v.ville());
            }
            JFreeChart g = ChartFactory.createBarChart("Heures prévues et diffusées par ville", null, "Heures", donnees,
                    PlotOrientation.VERTICAL, true, false, false);
            g.setBackgroundPaint(Color.WHITE);
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ChartUtils.writeChartAsPNG(png, g, 760, 280);
            Image image = Image.getInstance(png.toByteArray());
            image.scaleToFit(520, 200);
            image.setAlignment(Element.ALIGN_CENTER);
            doc.add(image);
        } catch (IOException | RuntimeException | Error e) {
            JOURNAL.warn("Graphique du rapport omis : {}", e.toString());
        }
    }

    private static String nombre(double v) {
        return String.format(Locale.FRANCE, v == Math.rint(v) ? "%.0f" : "%.2f", v);
    }

    private static void titre(Document doc, String texte) throws DocumentException {
        Paragraph p = new Paragraph(texte, SECTION);
        p.setSpacingBefore(14);
        p.setSpacingAfter(4);
        doc.add(p);
    }

    private static PdfPTable tableau(int colonnes, float... largeurs) throws DocumentException {
        PdfPTable t = new PdfPTable(colonnes);
        t.setWidthPercentage(100);
        t.setWidths(largeurs);
        return t;
    }

    private static void ligne(PdfPTable t, String libelle, String valeur) {
        t.addCell(new PdfPCell(new Phrase(libelle, CELLULE)));
        t.addCell(new PdfPCell(new Phrase(valeur, ENTETE)));
    }

    private static void entetes(PdfPTable t, String... textes) {
        for (String s : textes) {
            PdfPCell c = new PdfPCell(new Phrase(s, ENTETE));
            c.setBackgroundColor(new Color(0xE5, 0xE7, 0xEB));
            t.addCell(c);
        }
    }

    private static void cellules(PdfPTable t, String... textes) {
        for (String s : textes) {
            t.addCell(new PdfPCell(new Phrase(s == null ? "" : s, CELLULE)));
        }
    }
}
