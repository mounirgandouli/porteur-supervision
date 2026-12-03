package tn.tukhnanutha.campagnes.depot;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import tn.tukhnanutha.campagnes.domaine.Campagne;
import tn.tukhnanutha.campagnes.domaine.Ciblage;
import tn.tukhnanutha.campagnes.domaine.Creneau;
import tn.tukhnanutha.campagnes.domaine.PeriodeCampagne;
import tn.tukhnanutha.campagnes.domaine.StatutCampagne;
import tn.tukhnanutha.campagnes.domaine.TypePorteur;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Entité JPA interne (jamais exposée) ; les règles sont dans {@link Campagne}. */
@Entity
@Table(name = "campagne")
public class CampagneEntite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "annonceur_id")
    private Long annonceurId;
    private String titre;
    @Column(name = "date_debut")
    private LocalDate dateDebut;
    @Column(name = "date_fin")
    private LocalDate dateFin;
    private String creneaux;
    private String villes;
    private String types;
    private String porteurs;
    @Enumerated(EnumType.STRING)
    private StatutCampagne statut;
    @Column(name = "avec_visuel")
    private boolean avecVisuel;
    @Column(name = "validee_le")
    private Instant valideeLe;
    @Version
    private Long version;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "campagne_ecran", joinColumns = @JoinColumn(name = "campagne_id"))
    @Column(name = "code")
    private Set<String> ecrans = new LinkedHashSet<>();

    protected CampagneEntite() {
    }

    public static CampagneEntite depuis(Campagne c) {
        CampagneEntite e = new CampagneEntite();
        e.id = c.id();
        e.copier(c);
        return e;
    }

    public void copier(Campagne c) {
        annonceurId = c.annonceurId();
        titre = c.titre();
        dateDebut = c.periode().debut();
        dateFin = c.periode().fin();
        creneaux = c.creneaux().stream().map(cr -> cr.debut() + "-" + cr.fin()).collect(Collectors.joining(","));
        villes = String.join("|", new TreeSet<>(c.ciblage().villes()));
        types = c.ciblage().types().stream().map(Enum::name).sorted().collect(Collectors.joining(","));
        porteurs = String.join(",", new TreeSet<>(c.ciblage().porteurs()));
        statut = c.statut();
        avecVisuel = c.avecVisuel();
        valideeLe = c.valideeLe();
        ecrans.clear();
        ecrans.addAll(c.ecransFiges());
    }

    public Campagne versDomaine() {
        List<Creneau> liste = new ArrayList<>();
        for (String s : creneaux.split(",")) {
            String[] p = s.split("-");
            liste.add(new Creneau(LocalTime.parse(p[0]), LocalTime.parse(p[1])));
        }
        Set<String> v = villes.isBlank() ? Set.of() : Set.of(villes.split("\\|"));
        Set<TypePorteur> t = types.isBlank() ? Set.of()
                : Arrays.stream(types.split(",")).map(TypePorteur::valueOf).collect(Collectors.toSet());
        Set<String> p = porteurs.isBlank() ? Set.of() : Set.of(porteurs.split(","));
        return new Campagne(id, annonceurId, titre, new PeriodeCampagne(dateDebut, dateFin), liste, new Ciblage(v, t, p),
                statut, new TreeSet<>(ecrans).stream().toList(), avecVisuel, valideeLe);
    }

    public Long getId() {
        return id;
    }
}
