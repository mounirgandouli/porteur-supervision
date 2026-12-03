package tn.tukhnanutha.campagnes.domaine;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.imageio.ImageIO;

/**
 * Contrôle d'un visuel téléversé (sans Spring) : PNG ou JPEG reconnus à leur signature (jamais à l'extension ni au
 * Content-Type), 5 Mo au plus, 640×360 à 4096×4096, rapport largeur/hauteur entre 1:3 et 3:1. L'image est décodée puis
 * ré-encodée, ce qui supprime métadonnées et données additionnelles (fichiers polyglottes).
 */
public final class ControleVisuel {

    public static final long TAILLE_MAX = 5L * 1024 * 1024;
    public static final int LARGEUR_MIN = 640;
    public static final int HAUTEUR_MIN = 360;
    public static final int COTE_MAX = 4096;

    private ControleVisuel() {
    }

    public enum Format {
        PNG("image/png", "png"), JPEG("image/jpeg", "jpg");

        private final String typeMime;
        private final String extension;

        Format(String typeMime, String extension) {
            this.typeMime = typeMime;
            this.extension = extension;
        }

        public String typeMime() { return typeMime; }
        public String extension() { return extension; }
    }

    /** Visuel contrôlé et ré-encodé, prêt à être stocké. */
    public record Visuel(Format format, int largeur, int hauteur, byte[] octets, String empreinteSha256) {
    }

    public static Visuel controler(byte[] donnees) {
        if (donnees == null || donnees.length == 0) {
            throw new DonneesInvalidesException("Le fichier est vide");
        }
        if (donnees.length > TAILLE_MAX) {
            throw new DonneesInvalidesException("Le fichier dépasse 5 Mo");
        }
        Format format = detecter(donnees);
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(donnees));
        } catch (IOException | RuntimeException e) {
            throw new DonneesInvalidesException("L'image est illisible ou corrompue");
        }
        if (image == null) {
            throw new DonneesInvalidesException("L'image est illisible ou corrompue");
        }
        int l = image.getWidth();
        int h = image.getHeight();
        if (l > COTE_MAX || h > COTE_MAX) {
            throw new DonneesInvalidesException("L'image dépasse " + COTE_MAX + " × " + COTE_MAX + " pixels");
        }
        if (l < LARGEUR_MIN || h < HAUTEUR_MIN) {
            throw new DonneesInvalidesException("L'image est trop petite : " + LARGEUR_MIN + " × " + HAUTEUR_MIN
                    + " pixels au minimum");
        }
        double rapport = (double) l / h;
        if (rapport < 1.0 / 3 || rapport > 3) {
            throw new DonneesInvalidesException("Le rapport largeur/hauteur doit rester entre 1:3 et 3:1");
        }
        byte[] sortie = reencoder(image, format);
        if (sortie.length > TAILLE_MAX) {
            throw new DonneesInvalidesException("Le fichier dépasse 5 Mo");
        }
        return new Visuel(format, l, h, sortie, sha256(sortie));
    }

    private static Format detecter(byte[] d) {
        if (d.length >= 8 && (d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G'
                && d[4] == 0x0D && d[5] == 0x0A && d[6] == 0x1A && d[7] == 0x0A) {
            return Format.PNG;
        }
        if (d.length >= 3 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8 && (d[2] & 0xFF) == 0xFF) {
            return Format.JPEG;
        }
        throw new DonneesInvalidesException("Format non pris en charge : PNG ou JPEG uniquement");
    }

    private static byte[] reencoder(BufferedImage image, Format format) {
        try {
            BufferedImage source = image;
            if (format == Format.JPEG && image.getType() != BufferedImage.TYPE_INT_RGB) {
                source = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
                source.getGraphics().drawImage(image, 0, 0, java.awt.Color.WHITE, null);
            }
            ByteArrayOutputStream sortie = new ByteArrayOutputStream();
            if (!ImageIO.write(source, format.extension() , sortie)) {
                throw new DonneesInvalidesException("L'image ne peut pas être ré-encodée");
            }
            return sortie.toByteArray();
        } catch (IOException e) {
            throw new DonneesInvalidesException("L'image ne peut pas être ré-encodée");
        }
    }

    private static String sha256(byte[] octets) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(octets));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
