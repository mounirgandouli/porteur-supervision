package tn.tukhnanutha.simulateur.modele;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Crée un parc de Porteurs virtuels répartis dans des villes tunisiennes. */
public final class GenerateurParc {

    private record Ville(String nom, String code, double lat, double lng) {
    }

    private static final List<Ville> VILLES = List.of(
            new Ville("Tunis", "TUN", 36.8065, 10.1815),
            new Ville("Sousse", "SOU", 35.8256, 10.6360),
            new Ville("Sfax", "SFX", 34.7406, 10.7603),
            new Ville("Nabeul", "NAB", 36.4561, 10.7376),
            new Ville("Bizerte", "BIZ", 37.2744, 9.8739),
            new Ville("Kairouan", "KAI", 35.6781, 10.0963),
            new Ville("Monastir", "MON", 35.7643, 10.8113),
            new Ville("Gabès", "GAB", 33.8815, 10.0982)
    );

    /** Répartition des types : beaucoup de C (trottoirs), peu de A (places). */
    private static final TypePorteur[] TYPES = {
            TypePorteur.A, TypePorteur.B, TypePorteur.C, TypePorteur.C, TypePorteur.D
    };

    private GenerateurParc() {
    }

    public static List<PorteurVirtuel> generer(int nombre, Random r) {
        List<PorteurVirtuel> parc = new ArrayList<>(nombre);
        int[] compteurParVille = new int[VILLES.size()];
        for (int i = 0; i < nombre; i++) {
            int indexVille = i % VILLES.size();
            Ville ville = VILLES.get(indexVille);
            compteurParVille[indexVille]++;
            String code = "TN-%s-%03d".formatted(ville.code(), compteurParVille[indexVille]);
            TypePorteur type = TYPES[r.nextInt(TYPES.length)];
            double lat = ville.lat() + (r.nextDouble() - 0.5) * 0.04;
            double lng = ville.lng() + (r.nextDouble() - 0.5) * 0.04;
            double batterie = 55 + r.nextDouble() * 40;
            parc.add(new PorteurVirtuel(code, type, ville.nom(), lat, lng, batterie, r));
        }
        return parc;
    }
}
