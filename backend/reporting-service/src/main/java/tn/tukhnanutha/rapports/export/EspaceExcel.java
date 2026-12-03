package tn.tukhnanutha.rapports.export;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
import tn.tukhnanutha.rapports.domaine.espaces.Redaction;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Rapport Excel d'un espace : « Synthèse », « Porteurs », « Incidents », une feuille par graphique et par détail. */
@Component
public class EspaceExcel {

    static final String SYNTHESE = "Synthèse";
    static final String PORTEURS = "Porteurs";
    static final String INCIDENTS = "Incidents";

    private final RapportsProperties proprietes;

    public EspaceExcel(RapportsProperties proprietes) {
        this.proprietes = proprietes;
    }

    public byte[] generer(EspaceDto e) {
        try (XSSFWorkbook classeur = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(classeur);
            Set<String> noms = new HashSet<>();

            Sheet s = feuille(classeur, noms, SYNTHESE);
            st.titre(s, e.titre() + " - " + e.filiale());
            ligne(s, "Période", e.periode());
            ligne(s, "Généré le", Redaction.date(e.genereLe(), proprietes.fuseau()));
            suivante(s);
            st.gras(s, "En bref");
            e.synthese().forEach(p -> ligne(s, p));
            suivante(s);
            ligne(s, "Recommandation", e.recommandation());
            suivante(s);
            st.entetes(s, "Indicateur", "Valeur", "Unité", "Période précédente", "Évolution", "Objectif", "Atteint");
            for (Chiffre c : e.chiffres()) {
                Row r = suivante(s);
                r.createCell(0).setCellValue(c.libelle());
                nombre(r, 1, c.valeur());
                r.createCell(2).setCellValue(c.unite());
                nombre(r, 3, c.precedent());
                r.createCell(4).setCellValue(EspacePdf.evolution(c));
                nombre(r, 5, c.objectif());
                r.createCell(6).setCellValue(c.atteint() == null ? "" : c.atteint() ? "oui" : "non");
            }

            Sheet p = feuille(classeur, noms, PORTEURS);
            List<String> entetes = new ArrayList<>(List.of("Porteur", "Ville", "État"));
            e.porteurs().colonnes().forEach(c -> entetes.add(c.libelle()));
            st.entetes(p, entetes.toArray(String[]::new));
            for (Ligne l : e.porteurs().lignes()) {
                List<String> v = new ArrayList<>(List.of(l.code(), l.ville(), l.etat().name()));
                for (Colonne c : e.porteurs().colonnes()) {
                    v.add(l.valeurs().getOrDefault(c.cle(), ""));
                }
                ligne(p, v.toArray(String[]::new));
            }

            Sheet i = feuille(classeur, noms, INCIDENTS);
            st.entetes(i, "Début", "Fin", "Porteur", "Ville", "Problème", "Gravité", "Durée", "État");
            for (Incident x : e.incidents()) {
                ligne(i, Redaction.date(x.debut(), proprietes.fuseau()),
                        x.fin() == null ? "" : Redaction.date(x.fin(), proprietes.fuseau()), x.code(), x.ville(),
                        x.description(), x.gravite(), x.duree(), x.etat());
            }

            for (Graphique g : e.graphiques()) {
                Sheet gs = feuille(classeur, noms, g.titre());
                List<String> t = new ArrayList<>(List.of(""));
                g.series().forEach(x -> t.add(x.nom() + (g.unite().isEmpty() ? "" : " (" + g.unite() + ")")));
                st.entetes(gs, t.toArray(String[]::new));
                for (int k = 0; k < g.categories().size(); k++) {
                    Row r = suivante(gs);
                    r.createCell(0).setCellValue(g.categories().get(k));
                    for (int n = 0; n < g.series().size(); n++) {
                        Serie x = g.series().get(n);
                        nombre(r, n + 1, k < x.valeurs().size() ? x.valeurs().get(k) : null);
                    }
                }
            }
            for (Detail d : e.details()) {
                Sheet ds = feuille(classeur, noms, d.titre());
                st.entetes(ds, d.colonnes().toArray(String[]::new));
                d.lignes().forEach(l -> ligne(ds, l.toArray(String[]::new)));
            }

            for (int k = 0; k < classeur.getNumberOfSheets(); k++) {
                for (int c = 0; c < 8; c++) {
                    classeur.getSheetAt(k).setColumnWidth(c, c == 0 ? 40 * 256 : 20 * 256);
                }
            }
            classeur.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Nom de feuille valide (31 caractères, sans / \ ? * [ ] :) et unique. */
    private static Sheet feuille(XSSFWorkbook classeur, Set<String> noms, String titre) {
        String base = WorkbookUtil.createSafeSheetName(titre);
        String nom = base;
        for (int n = 2; !noms.add(nom.toLowerCase()); n++) {
            nom = base.substring(0, Math.min(base.length(), 27)) + " " + n;
        }
        return classeur.createSheet(nom);
    }

    private static Row suivante(Sheet s) {
        return s.createRow(s.getPhysicalNumberOfRows() == 0 ? 0 : s.getLastRowNum() + 1);
    }

    private static void ligne(Sheet s, String... valeurs) {
        Row r = suivante(s);
        for (int i = 0; i < valeurs.length; i++) {
            r.createCell(i).setCellValue(valeurs[i] == null ? "" : valeurs[i]);
        }
    }

    private static void nombre(Row r, int colonne, Double valeur) {
        if (valeur != null) {
            r.createCell(colonne).setCellValue(valeur);
        }
    }

    private static final class Styles {
        private final CellStyle gras;
        private final CellStyle titre;

        Styles(XSSFWorkbook classeur) {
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

        void titre(Sheet s, String texte) {
            var c = suivante(s).createCell(0);
            c.setCellValue(texte);
            c.setCellStyle(titre);
        }

        void gras(Sheet s, String texte) {
            var c = suivante(s).createCell(0);
            c.setCellValue(texte);
            c.setCellStyle(gras);
        }

        void entetes(Sheet s, String... entetes) {
            Row r = suivante(s);
            for (int i = 0; i < entetes.length; i++) {
                var c = r.createCell(i);
                c.setCellValue(entetes[i]);
                c.setCellStyle(gras);
            }
        }
    }
}
