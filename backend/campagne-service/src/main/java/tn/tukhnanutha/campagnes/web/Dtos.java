package tn.tukhnanutha.campagnes.web;

import tn.tukhnanutha.campagnes.domaine.Annonceur;
import tn.tukhnanutha.campagnes.domaine.Conflit;
import tn.tukhnanutha.campagnes.domaine.Creneau;
import tn.tukhnanutha.campagnes.domaine.EcranParc;
import tn.tukhnanutha.campagnes.service.CampagneService;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Contrats REST (aucune entité JPA n'est exposée). */
public final class Dtos {

    private Dtos() {
    }

    public record DemandeAnnonceur(String nom, String contactNom, String contactCourriel, String contactTelephone,
                                   String secteur, Boolean actif) {
    }

    public record AnnonceurDto(Long id, String nom, String contactNom, String contactCourriel, String contactTelephone,
                               String secteur, String secteurLibelle, boolean actif) {
        public static AnnonceurDto de(Annonceur a) {
            return new AnnonceurDto(a.id(), a.nom(), a.contactNom(), a.contactCourriel(), a.contactTelephone(),
                    a.secteur().name(), a.secteur().libelle(), a.actif());
        }
    }

    public record CreneauDto(String debut, String fin) {
        public static CreneauDto de(Creneau c) {
            return new CreneauDto(c.debut().toString(), c.fin().toString());
        }
    }

    public record DemandeCampagne(Long annonceurId, String titre, LocalDate dateDebut, LocalDate dateFin,
                                  List<CreneauDto> creneaux, List<String> villes, List<String> types,
                                  List<String> porteurs) {
    }

    public record DemandeFin(LocalDate dateFin) {
    }

    public record VisuelDto(String nomOrigine, String typeMime, int largeur, int hauteur, long taille, String sha256,
                            Instant televerseLe) {
    }

    public record CampagneDto(Long id, Long annonceurId, String annonceurNom, String titre, LocalDate dateDebut,
                              LocalDate dateFin, List<CreneauDto> creneaux, List<String> villes, List<String> types,
                              List<String> porteurs, String statut, String statutLibelle, List<String> ecrans,
                              boolean avecVisuel, VisuelDto visuel, Instant valideeLe) {
        public static CampagneDto de(CampagneService.Vue v) {
            var c = v.campagne();
            VisuelDto visuel = v.visuel() == null ? null : new VisuelDto(v.visuel().getNomOrigine(),
                    v.visuel().getTypeMime(), v.visuel().getLargeur(), v.visuel().getHauteur(), v.visuel().getTaille(),
                    v.visuel().getSha256(), v.visuel().getTeleverseLe());
            return new CampagneDto(c.id(), c.annonceurId(), v.annonceurNom(), c.titre(), c.periode().debut(),
                    c.periode().fin(), c.creneaux().stream().map(CreneauDto::de).toList(),
                    c.ciblage().villes().stream().sorted().toList(),
                    c.ciblage().types().stream().map(Enum::name).sorted().toList(),
                    c.ciblage().porteurs().stream().sorted().toList(), c.statut().name(), c.statut().libelle(),
                    c.ecransFiges(), c.avecVisuel(), visuel, c.valideeLe());
        }
    }

    public record EcranDto(String code, String ville, String type, String statutParc) {
        public static EcranDto de(EcranParc p) {
            return new EcranDto(p.code(), p.ville(), p.type().name(), p.statutParc());
        }
    }

    public record ApercuDto(List<EcranDto> ecrans, List<Conflit> conflits) {
        public static ApercuDto de(CampagneService.Apercu a) {
            return new ApercuDto(a.ecrans().stream().map(EcranDto::de).toList(), a.conflits());
        }
    }
}
