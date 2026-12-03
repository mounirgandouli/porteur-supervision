package tn.tukhnanutha.campagnes.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tn.tukhnanutha.campagnes.CampagnesProperties;
import tn.tukhnanutha.campagnes.depot.AnnonceurEntite;
import tn.tukhnanutha.campagnes.depot.CampagneEntite;
import tn.tukhnanutha.campagnes.depot.AnnonceurRepository;
import tn.tukhnanutha.campagnes.depot.CampagneRepository;
import tn.tukhnanutha.campagnes.depot.VisuelRepository;
import tn.tukhnanutha.campagnes.depot.VisuelEntite;
import tn.tukhnanutha.campagnes.domaine.Annonceur;
import tn.tukhnanutha.campagnes.domaine.Campagne;
import tn.tukhnanutha.campagnes.domaine.Ciblage;
import tn.tukhnanutha.campagnes.domaine.Conflit;
import tn.tukhnanutha.campagnes.domaine.ControleVisuel;
import tn.tukhnanutha.campagnes.domaine.Creneau;
import tn.tukhnanutha.campagnes.domaine.DetecteurConflits;
import tn.tukhnanutha.campagnes.domaine.EcranParc;
import tn.tukhnanutha.campagnes.domaine.OperationRefuseeException;
import tn.tukhnanutha.campagnes.domaine.PeriodeCampagne;
import tn.tukhnanutha.campagnes.domaine.SecteurAnnonceur;
import tn.tukhnanutha.campagnes.domaine.StatutCampagne;
import tn.tukhnanutha.campagnes.parc.RegistreParc;
import tn.tukhnanutha.campagnes.stockage.StockageVisuels;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Annonceurs et campagnes. Toute mutation passe par un verrou en mémoire et une transaction (instance unique, comme
 * incident-service) : la détection de conflits et le changement de statut ne se croisent jamais.
 */
@Service
public class CampagneService {

    /** Écrans d'un ciblage et conflits qu'entraînerait sa validation. */
    public record Apercu(List<EcranParc> ecrans, List<Conflit> conflits) {
    }

    /** Une campagne avec son annonceur et son visuel. */
    public record Vue(Campagne campagne, String annonceurNom, VisuelEntite visuel) {
    }

    public record FichierVisuel(String typeMime, byte[] octets) {
    }

    /** Valeurs d'une demande de campagne, déjà converties en types du domaine. */
    public record DonneesCampagne(Long annonceurId, String titre, PeriodeCampagne periode, List<Creneau> creneaux,
                                  Ciblage ciblage) {
    }

    private final ReentrantLock verrou = new ReentrantLock();
    private final TransactionTemplate transaction;
    private final AnnonceurRepository annonceurs;
    private final CampagneRepository campagnes;
    private final VisuelRepository visuels;
    private final RegistreParc registre;
    private final StockageVisuels stockage;
    private final Clock horloge;
    private final ZoneId fuseau;

    public CampagneService(PlatformTransactionManager gestionnaire, AnnonceurRepository annonceurs,
                           CampagneRepository campagnes, VisuelRepository visuels, RegistreParc registre,
                           StockageVisuels stockage, Clock horloge, CampagnesProperties proprietes) {
        this.transaction = new TransactionTemplate(gestionnaire);
        this.annonceurs = annonceurs;
        this.campagnes = campagnes;
        this.visuels = visuels;
        this.registre = registre;
        this.stockage = stockage;
        this.horloge = horloge;
        this.fuseau = ZoneId.of(proprietes.fuseau());
    }

    private <T> T exclusif(Supplier<T> action) {
        verrou.lock();
        try {
            return transaction.execute(statut -> action.get());
        } finally {
            verrou.unlock();
        }
    }

    public LocalDate aujourdhui() {
        return LocalDate.now(horloge.withZone(fuseau));
    }

    // --- Annonceurs ---

    public List<Annonceur> listerAnnonceurs() {
        return annonceurs.findAll().stream().map(AnnonceurEntite::versDomaine)
                .sorted(Comparator.comparing(a -> a.nom().toLowerCase())).toList();
    }

    public Annonceur obtenirAnnonceur(long id) {
        return annonceurs.findById(id).map(AnnonceurEntite::versDomaine)
                .orElseThrow(() -> new RessourceIntrouvableException("Annonceur introuvable"));
    }

    public Annonceur creerAnnonceur(String nom, String contactNom, String courriel, String telephone,
                                    SecteurAnnonceur secteur) {
        return exclusif(() -> {
            Annonceur a = new Annonceur(nom, contactNom, courriel, telephone, secteur);
            if (annonceurs.existsByNomIgnoreCase(a.nom())) {
                throw new OperationRefuseeException("Un annonceur porte déjà le nom « " + a.nom() + " »");
            }
            return annonceurs.save(AnnonceurEntite.depuis(a)).versDomaine();
        });
    }

    public Annonceur modifierAnnonceur(long id, String nom, String contactNom, String courriel, String telephone,
                                       SecteurAnnonceur secteur, Boolean actif) {
        return exclusif(() -> {
            AnnonceurEntite e = annonceurs.findById(id)
                    .orElseThrow(() -> new RessourceIntrouvableException("Annonceur introuvable"));
            Annonceur a = e.versDomaine();
            a.renseigner(nom, contactNom, courriel, telephone, secteur);
            if (actif != null) {
                if (actif) {
                    a.reactiver();
                } else {
                    a.desactiver();
                }
            }
            annonceurs.findByNomIgnoreCase(a.nom()).filter(autre -> !autre.getId().equals(id)).ifPresent(autre -> {
                throw new OperationRefuseeException("Un annonceur porte déjà le nom « " + a.nom() + " »");
            });
            e.copier(a);
            return annonceurs.save(e).versDomaine();
        });
    }

    // --- Campagnes ---

    private Vue vue(CampagneEntite e) {
        Campagne c = e.versDomaine();
        String nom = annonceurs.findById(c.annonceurId()).map(AnnonceurEntite::versDomaine).map(Annonceur::nom).orElse("?");
        return new Vue(c, nom, visuels.findById(e.getId()).orElse(null));
    }

    private CampagneEntite entite(long id) {
        return campagnes.findById(id).orElseThrow(() -> new RessourceIntrouvableException("Campagne introuvable"));
    }

    public List<Vue> lister(Optional<StatutCampagne> statut, Optional<Long> annonceurId, Optional<String> ville) {
        return campagnes.findAllByOrderByIdDesc().stream().map(this::vue)
                .filter(v -> statut.map(s -> v.campagne().statut() == s).orElse(true))
                .filter(v -> annonceurId.map(a -> v.campagne().annonceurId().equals(a)).orElse(true))
                .filter(v -> ville.map(vi -> v.campagne().ciblage().villes().stream().anyMatch(x -> x.equalsIgnoreCase(vi))
                        || v.campagne().ecransFiges().stream().anyMatch(code -> registre.trouver(code)
                        .map(p -> vi.equalsIgnoreCase(p.ville())).orElse(false))).orElse(true))
                .toList();
    }

    public Vue obtenir(long id) {
        return vue(entite(id));
    }

    public Vue creer(DonneesCampagne d) {
        return exclusif(() -> {
            exigerAnnonceurActif(d.annonceurId());
            Campagne c = new Campagne(d.annonceurId(), d.titre(), d.periode(), d.creneaux(), d.ciblage(), aujourdhui());
            return vue(campagnes.save(CampagneEntite.depuis(c)));
        });
    }

    private void exigerAnnonceurActif(Long annonceurId) {
        Annonceur a = obtenirAnnonceur(annonceurId == null ? -1 : annonceurId);
        if (!a.actif()) {
            throw new OperationRefuseeException("L'annonceur « " + a.nom() + " » est désactivé");
        }
    }

    public Vue modifier(long id, DonneesCampagne d) {
        return exclusif(() -> {
            CampagneEntite e = entite(id);
            Campagne c = e.versDomaine();
            exigerAnnonceurActif(d.annonceurId());
            c.modifier(d.annonceurId(), d.titre(), d.periode(), d.creneaux(), d.ciblage(), aujourdhui());
            e.copier(c);
            return vue(campagnes.save(e));
        });
    }

    public void supprimer(long id) {
        exclusif(() -> {
            CampagneEntite e = entite(id);
            if (!e.versDomaine().supprimable()) {
                throw new OperationRefuseeException("Seul un brouillon jamais validé peut être supprimé");
            }
            visuels.findById(id).ifPresent(v -> {
                visuels.delete(v);
                stockage.supprimer(v.getNomStockage());
            });
            campagnes.delete(e);
            return null;
        });
    }

    public Vue televerserVisuel(long id, String nomOrigine, byte[] octets) {
        return exclusif(() -> {
            CampagneEntite e = entite(id);
            Campagne c = e.versDomaine();
            var controle = ControleVisuel.controler(octets);
            c.visuelTeleverse();
            String nom = UUID.randomUUID() + "." + controle.format().extension();
            stockage.ecrire(nom, controle.octets());
            String ancien = visuels.findById(id).map(VisuelEntite::getNomStockage).orElse(null);
            String propre = nomOrigine == null || nomOrigine.isBlank() ? "visuel"
                    : nomOrigine.replaceAll("[\\\\/\\p{Cntrl}]", "_");
            propre = propre.length() > 255 ? propre.substring(propre.length() - 255) : propre;
            visuels.save(new VisuelEntite(id, nom, propre, controle.format().typeMime(), controle.largeur(),
                    controle.hauteur(), controle.octets().length, controle.empreinteSha256(), horloge.instant()));
            if (ancien != null) {
                stockage.supprimer(ancien);
            }
            e.copier(c);
            return vue(campagnes.save(e));
        });
    }

    public FichierVisuel lireVisuel(long id) {
        VisuelEntite v = visuels.findById(id).orElseThrow(() -> new RessourceIntrouvableException("Visuel introuvable"));
        return new FichierVisuel(v.getTypeMime(), stockage.lire(v.getNomStockage()));
    }

    /** Campagnes dont les créneaux sont actifs (statut EN_COURS), pour la réconciliation de la diffusion. */
    public List<Campagne> campagnesEnCours() {
        return campagnes.findAll().stream().map(CampagneEntite::versDomaine)
                .filter(c -> c.statut() == StatutCampagne.EN_COURS).toList();
    }

    private List<Campagne> toutes() {
        return campagnes.findAll().stream().map(CampagneEntite::versDomaine).toList();
    }

    public Apercu apercuCiblage(Ciblage ciblage) {
        return new Apercu(ciblage.resoudre(registre.tous()), List.of());
    }

    /** Aperçu sans effet : écrans que la validation figerait et conflits qu'elle rencontrerait. */
    public Apercu verifier(long id) {
        Campagne c = entite(id).versDomaine();
        if (c.statut() == StatutCampagne.BROUILLON) {
            List<EcranParc> ecrans = c.ciblage().resoudre(registre.tous());
            var candidat = c.candidat(ecrans.stream().map(EcranParc::code).toList());
            return new Apercu(ecrans, DetecteurConflits.detecter(candidat, toutes()));
        }
        List<EcranParc> ecrans = c.ecransFiges().stream().map(registre::trouver).flatMap(Optional::stream).toList();
        return new Apercu(ecrans, DetecteurConflits.detecter(c.candidat(), toutes()));
    }

    public Vue valider(long id) {
        return exclusif(() -> {
            CampagneEntite e = entite(id);
            Campagne c = e.versDomaine();
            List<EcranParc> ecrans = c.ciblage().resoudre(registre.tous());
            List<Conflit> conflits = DetecteurConflits.detecter(c.candidat(ecrans.stream().map(EcranParc::code).toList()),
                    toutes());
            c.valider(ecrans, conflits, horloge.instant(), aujourdhui());
            e.copier(c);
            return vue(campagnes.save(e));
        });
    }

    public Vue suspendre(long id) {
        return muter(id, Campagne::suspendre);
    }

    public Vue repasserEnBrouillon(long id) {
        return muter(id, Campagne::repasserEnBrouillon);
    }

    public Vue reprendre(long id) {
        return exclusif(() -> {
            CampagneEntite e = entite(id);
            Campagne c = e.versDomaine();
            c.reprendre(DetecteurConflits.detecter(c.candidat(), toutes()), aujourdhui());
            e.copier(c);
            return vue(campagnes.save(e));
        });
    }

    public Vue prolonger(long id, LocalDate nouvelleFin) {
        return exclusif(() -> {
            CampagneEntite e = entite(id);
            Campagne c = e.versDomaine();
            List<Conflit> conflits = nouvelleFin == null || !nouvelleFin.isAfter(c.periode().fin()) ? List.of()
                    : DetecteurConflits.detecter(new Campagne.Candidat(id, new PeriodeCampagne(c.periode().debut(),
                    nouvelleFin), c.creneaux(), c.ecransFiges()), toutes());
            c.prolonger(nouvelleFin, conflits);
            e.copier(c);
            return vue(campagnes.save(e));
        });
    }

    private Vue muter(long id, java.util.function.Consumer<Campagne> action) {
        return exclusif(() -> {
            CampagneEntite e = entite(id);
            Campagne c = e.versDomaine();
            action.accept(c);
            e.copier(c);
            return vue(campagnes.save(e));
        });
    }

    /** Passages automatiques PLANIFIEE → EN_COURS → TERMINEE selon la date réelle (idempotent). */
    public int synchroniserDates() {
        return exclusif(() -> {
            int n = 0;
            for (CampagneEntite e : campagnes.findAll()) {
                Campagne c = e.versDomaine();
                if (c.synchroniserAvecDate(aujourdhui())) {
                    e.copier(c);
                    campagnes.save(e);
                    n++;
                }
            }
            return n;
        });
    }
}
