package tn.tukhnanutha.rapports.export;

import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartUtils;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.plot.PlotOrientation;
import org.jfree.data.category.DefaultCategoryDataset;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Graphiques des rapports PDF (JFreeChart, rendus en PNG sans écran). */
final class Graphiques {

    private Graphiques() {
    }

    static final int LARGEUR = 760;
    static final int HAUTEUR = 300;

    /** Données d'un graphique : séries × catégories (tranches, villes, heures…). */
    static DefaultCategoryDataset donnees() {
        return new DefaultCategoryDataset();
    }

    static byte[] courbes(String titre, String axe, DefaultCategoryDataset donnees) {
        return png(ChartFactory.createLineChart(titre, null, axe, donnees, PlotOrientation.VERTICAL, true, false, false));
    }

    static byte[] barres(String titre, String axe, DefaultCategoryDataset donnees) {
        return png(ChartFactory.createBarChart(titre, null, axe, donnees, PlotOrientation.VERTICAL,
                donnees.getRowCount() > 1, false, false));
    }

    private static byte[] png(JFreeChart graphique) {
        graphique.setBackgroundPaint(Color.WHITE);
        graphique.getPlot().setBackgroundPaint(new Color(0xF4, 0xF5, 0xF7));
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ChartUtils.writeChartAsPNG(out, graphique, LARGEUR, HAUTEUR);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
