package tn.tukhnanutha.campagnes.domaine;

import java.util.Collection;

/**
 * Audience estimée d'une campagne (sans Spring) : somme, sur les écrans, de la moyenne des utilisateurs Wi-Fi mesurés
 * pendant la diffusion effective (même méthode que l'audience du service Rapports), et utilisateur·heures. C'est une
 * estimation par connexions Wi-Fi, pas un comptage de regards.
 */
public final class CalculAudience {

    private CalculAudience() {
    }

    public record Resultat(double audienceEstimee, double utilisateurHeures) {
    }

    public static Resultat calculer(Collection<CumulDiffusion> parEcran) {
        double audience = 0;
        double secondes = 0;
        for (CumulDiffusion c : parEcran) {
            audience += c.audienceMoyenne();
            secondes += c.wifiSecondes();
        }
        return new Resultat(audience, secondes / 3600.0);
    }
}
