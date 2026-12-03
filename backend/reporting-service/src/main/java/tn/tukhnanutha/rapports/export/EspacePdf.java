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
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Chiffre;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Colonne;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Detail;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.EspaceDto;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Graphique;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Incident;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Ligne;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Serie;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.TypeGraphique;
import tn.tukhnanutha.rapports.domaine.espaces.Redaction;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Rapport PDF d'un espace filiale : synthèse rédigée et recommandation, chiffres clés comparés, graphiques,
 * liste des Porteurs, incidents, puis les détails.
 */
@Component
public class EspacePdf {

    private static final Font TITRE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18);
    private static final Font SECTION = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13, new Color(0x11, 0x18, 0x27));
    private static final Font TEXTE = FontFactory.getFont(FontFactory.HELVETICA, 10);
    private static final Font FORT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
    private static final Font DISCRET = FontFactory.getFont(FontFactory.HELVETICA, 9, new Color(0x6B, 0x72, 0x80));
    private static final Font ENTETE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9);
    private static final Font CELLULE = FontFactory.getFont(FontFactory.HELVETICA, 9);
    private static final Color VERT = new Color(0xDC, 0xFC, 0xE7);
    private static final Color ROUGE = new Color(0xFE, 0xE2, 0xE2);

    private final RapportsProperties proprietes;

    public EspacePdf(RapportsProperties proprietes) {
        this.proprietes = proprietes;
    }

    public byte[] generer(EspaceDto e) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
        try {
            PdfWriter.getInstance(doc, out);
            doc.addTitle(e.titre() + " - " + e.filiale());
            doc.open();
            doc.add(new Paragraph(e.titre() + " - rapport " + e.filiale(), TITRE));
            doc.add(new Paragraph("Période : " + e.periode(), TEXTE));
            doc.add(new Paragraph("Généré le " + Redaction.date(e.genereLe(), proprietes.fuseau()), DISCRET));

            titre(doc, "En bref");
            for (String phrase : e.synthese()) {
                texte(doc, phrase);
            }
            Paragraph reco = new Paragraph();
            reco.add(new Phrase("Recommandation : ", FORT));
            reco.add(new Phrase(e.recommandation(), TEXTE));
            reco.setSpacingAfter(6);
            doc.add(reco);

            titre(doc, "Chiffres clés");
            PdfPTable chiffres = tableau(new float[]{3, 2, 2, 3, 2}, "Indicateur", "Valeur", "Période précédente",
                    "Évolution", "Objectif");
            for (Chiffre c : e.chiffres()) {
                Color fond = c.atteint() == null ? null : c.atteint() ? VERT : ROUGE;
                cellule(chiffres, c.libelle(), null);
                cellule(chiffres, c.texte(), fond);
                cellule(chiffres, c.precedent() == null ? "—" : Redaction.nombre(c.precedent(), c.unite()), null);
                cellule(chiffres, evolution(c), null);
                cellule(chiffres, c.objectifTexte() == null ? "—" : c.objectifTexte()
                        + (c.atteint() == null ? "" : c.atteint() ? " (atteint)" : " (non atteint)"), fond);
            }
            doc.add(chiffres);

            for (Graphique g : e.graphiques()) {
                graphique(doc, g);
            }

            titre(doc, "Vos Porteurs");
            List<String> entetes = new ArrayList<>(List.of("Porteur", "Ville"));
            e.porteurs().colonnes().forEach(c -> entetes.add(c.libelle()));
            PdfPTable porteurs = tableau(null, entetes.toArray(String[]::new));
            for (Ligne l : e.porteurs().lignes()) {
                cellule(porteurs, l.code(), null);
                cellule(porteurs, l.ville(), null);
                for (Colonne c : e.porteurs().colonnes()) {
                    cellule(porteurs, l.valeurs().getOrDefault(c.cle(), "—"), null);
                }
            }
            doc.add(porteurs);

            titre(doc, "Incidents de la période");
            if (e.incidents().isEmpty()) {
                texte(doc, "Aucun incident sur la période.");
            } else {
                PdfPTable incidents = tableau(new float[]{2, 2, 2, 3, 2, 2, 2}, "Début", "Porteur", "Ville", "Problème",
                        "Gravité", "Durée", "État");
                for (Incident i : e.incidents()) {
                    for (String v : List.of(Redaction.date(i.debut(), proprietes.fuseau()), i.code(), i.ville(),
                            i.description(), i.gravite(), i.duree(), i.etat())) {
                        cellule(incidents, v, null);
                    }
                }
                doc.add(incidents);
            }

            for (Detail d : e.details()) {
                titre(doc, d.titre());
                if (d.lignes().isEmpty()) {
                    texte(doc, "Rien à signaler.");
                    continue;
                }
                PdfPTable t = tableau(null, d.colonnes().toArray(String[]::new));
                d.lignes().forEach(l -> l.forEach(v -> cellule(t, v, null)));
                doc.add(t);
            }
            doc.close();
        } catch (DocumentException | IOException ex) {
            throw new IllegalStateException("Génération du rapport PDF impossible : " + ex.getMessage(), ex);
        }
        return out.toByteArray();
    }

    static String evolution(Chiffre c) {
        return switch (c.tendance()) {
            case HAUSSE -> "en hausse";
            case BAISSE -> "en baisse";
            case STABLE -> "stable";
            case INCONNUE -> "—";
        };
    }

    private static void graphique(Document doc, Graphique g) throws DocumentException, IOException {
        DefaultCategoryDataset donnees = Graphiques.donnees();
        for (Serie s : g.series()) {
            for (int i = 0; i < g.categories().size() && i < s.valeurs().size(); i++) {
                if (s.valeurs().get(i) != null) {
                    donnees.addValue(s.valeurs().get(i), s.nom(), g.categories().get(i));
                }
            }
        }
        if (donnees.getColumnCount() == 0) {
            return;
        }
        byte[] png = g.type() == TypeGraphique.COURBES ? Graphiques.courbes(g.titre(), g.unite(), donnees)
                : Graphiques.barres(g.titre(), g.unite(), donnees);
        Image image = Image.getInstance(png);
        image.scaleToFit(PageSize.A4.getWidth() - 72, 230);
        image.setAlignment(Element.ALIGN_CENTER);
        doc.add(image);
    }

    private static void titre(Document doc, String texte) throws DocumentException {
        Paragraph p = new Paragraph(texte, SECTION);
        p.setSpacingBefore(14);
        p.setSpacingAfter(6);
        doc.add(p);
    }

    private static void texte(Document doc, String contenu) throws DocumentException {
        Paragraph p = new Paragraph(contenu, TEXTE);
        p.setSpacingAfter(4);
        doc.add(p);
    }

    private static PdfPTable tableau(float[] largeurs, String... entetes) throws DocumentException {
        PdfPTable t = new PdfPTable(entetes.length);
        if (largeurs != null) {
            t.setWidths(largeurs);
        }
        t.setWidthPercentage(100);
        t.setSpacingAfter(8);
        t.setHeaderRows(1);
        for (String e : entetes) {
            PdfPCell c = new PdfPCell(new Phrase(e, ENTETE));
            c.setBackgroundColor(new Color(0xF3, 0xF4, 0xF6));
            t.addCell(c);
        }
        return t;
    }

    private static void cellule(PdfPTable t, String valeur, Color fond) {
        PdfPCell c = new PdfPCell(new Phrase(valeur == null ? "—" : valeur, CELLULE));
        if (fond != null) {
            c.setBackgroundColor(fond);
        }
        t.addCell(c);
    }
}
