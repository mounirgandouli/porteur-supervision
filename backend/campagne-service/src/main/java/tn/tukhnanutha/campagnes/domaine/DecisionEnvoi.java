package tn.tukhnanutha.campagnes.domaine;

import java.time.Duration;
import java.time.Instant;

/**
 * Faut-il envoyer une commande de changement de contenu à un écran ? (sans Spring) Oui si le contenu mesuré diffère du
 * contenu voulu, que l'écran peut recevoir une commande (EN_SERVICE, en ligne, mesure récente) et que la dernière
 * tentative pour ce même contenu est assez ancienne (attente qui double à chaque échec, plafonnée).
 */
public final class DecisionEnvoi {

    private DecisionEnvoi() {
    }

    /** Dernière tentative d'un écran : contenu visé, instant, nombre de tentatives pour ce contenu. */
    public record EssaiPrecedent(String contenuVoulu, Instant dernierEssai, int tentatives) {
    }

    public static Duration attente(int tentatives, Duration base, Duration plafond) {
        if (tentatives <= 0) {
            return Duration.ZERO;
        }
        long facteur = 1L << Math.min(tentatives - 1, 10);
        Duration d = base.multipliedBy(facteur);
        return d.compareTo(plafond) > 0 ? plafond : d;
    }

    public static boolean envoyer(EtatEcran etat, String contenuVoulu, EssaiPrecedent precedent, Instant maintenant,
                                  Duration peremptionMesure, Duration base, Duration plafond) {
        if (etat == null || !"EN_SERVICE".equals(etat.statutParc()) || etat.horsLigne()
                || etat.derniereMesure() == null
                || Duration.between(etat.derniereMesure(), maintenant).compareTo(peremptionMesure) > 0) {
            return false;
        }
        if (contenuVoulu.equals(etat.contenuEcran())) {
            return false;
        }
        if (precedent == null || !contenuVoulu.equals(precedent.contenuVoulu())) {
            return true;
        }
        return !maintenant.isBefore(precedent.dernierEssai().plus(attente(precedent.tentatives(), base, plafond)));
    }
}
