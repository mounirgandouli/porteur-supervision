package tn.tukhnanutha.campagnes.stockage;

import org.springframework.stereotype.Component;
import tn.tukhnanutha.campagnes.CampagnesProperties;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/** Fichiers dans le dossier du volume Docker ; les noms sont validés (UUID + extension) contre toute traversée. */
@Component
public class StockageVisuelsFichiers implements StockageVisuels {

    private static final Pattern NOM = Pattern.compile("[0-9a-f-]{36}\\.(png|jpg)");
    private final Path dossier;

    public StockageVisuelsFichiers(CampagnesProperties proprietes) {
        this.dossier = Path.of(proprietes.dossierVisuels()).toAbsolutePath().normalize();
    }

    private Path chemin(String nom) {
        if (!NOM.matcher(nom).matches()) {
            throw new IllegalArgumentException("Nom de stockage invalide");
        }
        Path p = dossier.resolve(nom).normalize();
        if (!p.startsWith(dossier)) {
            throw new IllegalArgumentException("Nom de stockage invalide");
        }
        return p;
    }

    @Override
    public void ecrire(String nom, byte[] octets) {
        try {
            Files.createDirectories(dossier);
            Files.write(chemin(nom), octets);
        } catch (IOException e) {
            throw new UncheckedIOException("Écriture du visuel impossible", e);
        }
    }

    @Override
    public byte[] lire(String nom) {
        try {
            return Files.readAllBytes(chemin(nom));
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture du visuel impossible", e);
        }
    }

    @Override
    public void supprimer(String nom) {
        try {
            Files.deleteIfExists(chemin(nom));
        } catch (IOException e) {
            throw new UncheckedIOException("Suppression du visuel impossible", e);
        }
    }
}
