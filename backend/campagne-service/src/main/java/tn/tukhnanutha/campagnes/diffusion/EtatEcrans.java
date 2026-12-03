package tn.tukhnanutha.campagnes.diffusion;

import org.springframework.stereotype.Component;
import tn.tukhnanutha.campagnes.domaine.EcranParc;
import tn.tukhnanutha.campagnes.domaine.EtatEcran;
import tn.tukhnanutha.campagnes.domaine.TypePorteur;
import tn.tukhnanutha.campagnes.kafka.Messages;
import tn.tukhnanutha.campagnes.parc.RegistreParcMemoire;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dernier état connu de chaque écran, reconstruit depuis les topics {@code parc}, {@code mesures}, {@code statuts} et
 * {@code alertes}. Tout est en mémoire (instance unique) ; Kafka rejoue ce qu'il faut au démarrage.
 */
@Component
public class EtatEcrans {

    private static final class Etat {
        volatile boolean horsLigne;
        volatile Instant derniereMesure;
        volatile Boolean ecranActif;
        volatile String contenu;
        volatile int wifi;
        final Set<Long> alertesEcran = ConcurrentHashMap.newKeySet();
    }

    private final Map<String, Etat> etats = new ConcurrentHashMap<>();
    private final RegistreParcMemoire registre;
    private final HorlogeDiffusion horloge;

    public EtatEcrans(RegistreParcMemoire registre, HorlogeDiffusion horloge) {
        this.registre = registre;
        this.horloge = horloge;
    }

    /** Oublie tout l'état mesuré (tests). */
    public void vider() {
        etats.clear();
    }

    private Etat etat(String code) {
        return etats.computeIfAbsent(code, c -> new Etat());
    }

    /** Événement du registre : la fiche remplace l'ancienne ; SUPPRESSION retire le Porteur. */
    public void appliquerParc(Messages.EvenementParc e) {
        if (e == null || e.porteurCode() == null) {
            return;
        }
        if ("SUPPRESSION".equals(e.type())) {
            registre.retirer(e.porteurCode());
            etats.remove(e.porteurCode());
            return;
        }
        Messages.FichePorteur f = e.porteur();
        if (f == null || f.code() == null || f.type() == null || f.statut() == null) {
            return;
        }
        try {
            registre.enregistrer(new EcranParc(f.code(), f.ville(), TypePorteur.valueOf(f.type()), f.statut()));
        } catch (IllegalArgumentException typeInconnu) {
            // type inconnu : le Porteur n'est pas ciblable
        }
    }

    public void appliquerMesure(Messages.MesureRecue m) {
        if (m == null || m.porteurCode() == null) {
            return;
        }
        completerRegistre(m);
        Instant recue = m.recueA() != null ? m.recueA() : horloge.maintenant();
        horloge.observerMesure(m.heureSimulee(), recue);
        Etat e = etat(m.porteurCode());
        if (e.derniereMesure == null || !recue.isBefore(e.derniereMesure)) {
            e.derniereMesure = recue;
            e.ecranActif = m.ecranActif();
            e.contenu = m.contenuEcran();
            e.wifi = m.utilisateursWifi();
            e.horsLigne = false;
        }
    }

    /**
     * Filet de sécurité : le topic « parc » est compacté et republié par le service Parc, donc complet. Si un Porteur
     * émet pourtant des mesures sans figurer au registre (démarrage avant la republication), il y est ajouté avec le
     * type, la ville et le <b>statut administratif porté par la mesure</b> (le topic « statuts » ne porte que le statut
     * technique, EN_SERVICE / DEGRADE / HORS_LIGNE, qui ne dit rien d'une maintenance). Sans statut dans la mesure
     * (ancien message), rien n'est supposé : le Porteur reste inconnu jusqu'à son événement « parc ». Un Porteur déjà
     * connu n'est jamais modifié ici.
     */
    private void completerRegistre(Messages.MesureRecue m) {
        if (m.type() == null || m.ville() == null || m.statutParc() == null
                || registre.trouver(m.porteurCode()).isPresent()) {
            return;
        }
        try {
            registre.enregistrer(new EcranParc(m.porteurCode(), m.ville(), TypePorteur.valueOf(m.type()), m.statutParc()));
        } catch (IllegalArgumentException typeInconnu) {
            // type inconnu : le Porteur n'est pas ciblable
        }
    }

    public void appliquerStatut(Messages.ChangementStatut s) {
        if (s != null && s.porteurCode() != null && s.nouveauStatut() != null) {
            etat(s.porteurCode()).horsLigne = "HORS_LIGNE".equals(s.nouveauStatut());
        }
    }

    /** Seules les alertes sur l'écran (métrique ECRAN_ACTIF) comptent : ouvertes ou acquittées = panne active. */
    public void appliquerAlerte(Messages.AlerteRecue a) {
        if (a == null || a.id() == null || a.porteurCode() == null || !"ECRAN_ACTIF".equals(a.metrique())) {
            return;
        }
        Etat e = etat(a.porteurCode());
        if ("OUVERTE".equals(a.statut()) || "ACQUITTEE".equals(a.statut())) {
            e.alertesEcran.add(a.id());
        } else {
            e.alertesEcran.remove(a.id());
        }
    }

    /** État d'un écran du registre (inconnu du registre : null). */
    public EtatEcran etatDe(String code) {
        return registre.trouver(code).map(p -> {
            Etat e = etats.get(code);
            if (e == null) {
                return EtatEcran.inconnu(p.statutParc());
            }
            return new EtatEcran(p.statutParc(), e.horsLigne, e.derniereMesure, e.ecranActif, e.contenu,
                    !e.alertesEcran.isEmpty(), e.wifi);
        }).orElse(null);
    }
}
