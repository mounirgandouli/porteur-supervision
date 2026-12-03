package tn.tukhnanutha.utilisateurs.domaine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Mots de passe temporaires : 14 caractères, au moins une majuscule, une minuscule, un chiffre et un symbole,
 * sans caractères ambigus à la lecture (0/O, 1/l/I). L'utilisateur doit le changer à la première connexion.
 */
public class GenerateurMotDePasse {

    static final int LONGUEUR = 14;
    private static final String MAJUSCULES = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String MINUSCULES = "abcdefghijkmnopqrstuvwxyz";
    private static final String CHIFFRES = "23456789";
    private static final String SYMBOLES = "!#%+=?@";
    private static final String TOUS = MAJUSCULES + MINUSCULES + CHIFFRES + SYMBOLES;

    private final Random aleatoire;

    /** @param aleatoire SecureRandom en production ; graine fixe possible dans les tests */
    public GenerateurMotDePasse(Random aleatoire) {
        this.aleatoire = aleatoire;
    }

    public String generer() {
        List<Character> caracteres = new ArrayList<>(LONGUEUR);
        for (String famille : List.of(MAJUSCULES, MINUSCULES, CHIFFRES, SYMBOLES)) {
            caracteres.add(tirer(famille));
        }
        while (caracteres.size() < LONGUEUR) {
            caracteres.add(tirer(TOUS));
        }
        Collections.shuffle(caracteres, aleatoire);
        StringBuilder resultat = new StringBuilder(LONGUEUR);
        caracteres.forEach(resultat::append);
        return resultat.toString();
    }

    private char tirer(String famille) {
        return famille.charAt(aleatoire.nextInt(famille.length()));
    }
}
