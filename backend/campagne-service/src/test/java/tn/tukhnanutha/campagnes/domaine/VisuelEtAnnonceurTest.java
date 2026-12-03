package tn.tukhnanutha.campagnes.domaine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class VisuelEtAnnonceurTest {

    static byte[] image(int l, int h, String format) throws Exception {
        BufferedImage img = new BufferedImage(l, h, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < l; x += 7) {
            img.setRGB(x, x % h, 0xFF8800);
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(img, format, o);
        return o.toByteArray();
    }

    @Test
    void pngEtJpegValidesSontReencodes() throws Exception {
        var png = ControleVisuel.controler(image(800, 450, "png"));
        assertThat(png.format()).isEqualTo(ControleVisuel.Format.PNG);
        assertThat(png.largeur()).isEqualTo(800);
        assertThat(png.hauteur()).isEqualTo(450);
        assertThat(png.empreinteSha256()).hasSize(64);
        var jpeg = ControleVisuel.controler(image(1280, 720, "jpg"));
        assertThat(jpeg.format()).isEqualTo(ControleVisuel.Format.JPEG);
        assertThat(jpeg.format().typeMime()).isEqualTo("image/jpeg");
    }

    @Test
    void fauxPngEtFormatsRefuses() {
        assertThatThrownBy(() -> ControleVisuel.controler("<svg xmlns='http://www.w3.org/2000/svg'/>".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("PNG ou JPEG");
        assertThatThrownBy(() -> ControleVisuel.controler("ceci n'est pas une image".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(DonneesInvalidesException.class);
        assertThatThrownBy(() -> ControleVisuel.controler(new byte[0])).isInstanceOf(DonneesInvalidesException.class);
        assertThatThrownBy(() -> ControleVisuel.controler(null)).isInstanceOf(DonneesInvalidesException.class);
        byte[] enTetePngSeul = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
        assertThatThrownBy(() -> ControleVisuel.controler(enTetePngSeul))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("illisible");
    }

    @Test
    void dimensionsEtRapport() throws Exception {
        assertThatThrownBy(() -> ControleVisuel.controler(image(600, 400, "png")))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("trop petite");
        assertThatThrownBy(() -> ControleVisuel.controler(image(4100, 700, "png")))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("4096");
        assertThatThrownBy(() -> ControleVisuel.controler(image(3000, 700, "png")))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("rapport");
    }

    @Test
    void tailleMaximale() {
        byte[] trop = new byte[(int) ControleVisuel.TAILLE_MAX + 1];
        assertThatThrownBy(() -> ControleVisuel.controler(trop))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("5 Mo");
    }

    @Test
    void donneesAjouteesApresLImageSontSupprimees() throws Exception {
        byte[] png = image(800, 450, "png");
        byte[] polyglotte = new byte[png.length + 20];
        System.arraycopy(png, 0, polyglotte, 0, png.length);
        System.arraycopy("<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8), 0, polyglotte, png.length, 20);
        var v = ControleVisuel.controler(polyglotte);
        assertThat(new String(v.octets(), StandardCharsets.ISO_8859_1)).doesNotContain("<script>");
    }

    @Test
    void annonceurValide() {
        Annonceur a = new Annonceur("  Délice SA ", "Sami Ben Ali", "sami@delice.tn", null, SecteurAnnonceur.COMMERCE);
        assertThat(a.nom()).isEqualTo("Délice SA");
        assertThat(a.contactTelephone()).isNull();
        assertThat(a.actif()).isTrue();
        a.renseigner("Délice", "Sami", null, "+216 71 000 000", SecteurAnnonceur.AUTRE);
        assertThat(a.contactCourriel()).isNull();
        a.desactiver();
        assertThat(a.actif()).isFalse();
    }

    @Test
    void annonceurInvalide() {
        assertThatThrownBy(() -> new Annonceur("A", "Sami", "s@d.tn", null, SecteurAnnonceur.AUTRE))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("nom de l'annonceur");
        assertThatThrownBy(() -> new Annonceur("Délice", " ", "s@d.tn", null, SecteurAnnonceur.AUTRE))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("contact");
        assertThatThrownBy(() -> new Annonceur("Délice", "Sami", null, " ", SecteurAnnonceur.AUTRE))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("au moins");
        assertThatThrownBy(() -> new Annonceur("Délice", "Sami", "pas-un-mail", null, SecteurAnnonceur.AUTRE))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("e-mail");
        assertThatThrownBy(() -> new Annonceur("Délice", "Sami", null, "abc", SecteurAnnonceur.AUTRE))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("téléphone");
        assertThatThrownBy(() -> new Annonceur("Délice", "Sami", "s@d.tn", null, null))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("secteur");
    }
}
