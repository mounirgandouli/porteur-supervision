package tn.tukhnanutha.rapports.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import tn.tukhnanutha.rapports.RapportsProperties;
import tn.tukhnanutha.rapports.domaine.Filiale;
import tn.tukhnanutha.rapports.domaine.Periode;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.EspaceDto;
import tn.tukhnanutha.rapports.export.EspaceExcel;
import tn.tukhnanutha.rapports.export.EspacePdf;
import tn.tukhnanutha.rapports.stockage.RapportHebdo;
import tn.tukhnanutha.rapports.stockage.RapportHebdoRepository;
import tn.tukhnanutha.rapports.stockage.ResumeRapportHebdo;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Optional;

/**
 * Rapports hebdomadaires des filiales : chaque lundi à 6 h (fuseau des rapports), la semaine précédente (lundi à
 * dimanche) de chaque filiale, en PDF et Excel. Idempotent : une semaine déjà générée n'est jamais refaite.
 */
@Service
public class RapportsHebdomadaires {

    static final LocalTime HEURE = LocalTime.of(6, 0);

    private static final Logger LOG = LoggerFactory.getLogger(RapportsHebdomadaires.class);

    private final Clock horloge;
    private final RapportsProperties proprietes;
    private final EspacesService espaces;
    private final EspacePdf pdf;
    private final EspaceExcel excel;
    private final RapportHebdoRepository rapports;

    public RapportsHebdomadaires(Clock horloge, RapportsProperties proprietes, EspacesService espaces, EspacePdf pdf,
                                 EspaceExcel excel, RapportHebdoRepository rapports) {
        this.horloge = horloge;
        this.proprietes = proprietes;
        this.espaces = espaces;
        this.pdf = pdf;
        this.excel = excel;
        this.rapports = rapports;
    }

    /** Lundi de la dernière semaine dont le rapport est dû (après lundi 6 h : la semaine précédente). */
    public LocalDate semaineDue() {
        ZonedDateTime maintenant = horloge.instant().atZone(proprietes.fuseau());
        LocalDate lundi = maintenant.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        boolean passe = !maintenant.toLocalDate().equals(lundi) || !maintenant.toLocalTime().isBefore(HEURE);
        return lundi.minusWeeks(passe ? 1 : 2);
    }

    /** Génère le rapport dû de chaque filiale qui ne l'a pas encore ; renvoie le nombre de rapports créés. */
    public int genererManquants() {
        LocalDate lundi = semaineDue();
        int crees = 0;
        for (Filiale f : Filiale.values()) {
            if (generer(f, lundi).isPresent()) {
                crees++;
            }
        }
        if (crees > 0) {
            LOG.info("{} rapport(s) hebdomadaire(s) générés pour la semaine du {}", crees, lundi);
        }
        return crees;
    }

    /** Rapport de la semaine commençant ce lundi, s'il n'existe pas encore. */
    public Optional<RapportHebdo> generer(Filiale f, LocalDate lundi) {
        if (rapports.existsByFilialeAndDebut(f.name(), lundi)) {
            return Optional.empty();
        }
        LocalDate dimanche = lundi.plusDays(6);
        EspaceDto e = espaces.construire(f, Periode.PERSONNALISEE, lundi, dimanche);
        try {
            return Optional.of(rapports.save(new RapportHebdo(f.name(), lundi, dimanche, horloge.instant(),
                    pdf.generer(e), excel.generer(e))));
        } catch (DataIntegrityViolationException ex) {
            // généré entre-temps (rattrapage et lundi 6 h en même temps)
            return Optional.empty();
        }
    }

    public List<ResumeRapportHebdo> historique(Filiale f) {
        return rapports.historique(f.name());
    }

    /** Rapport d'une filiale (vide s'il n'existe pas ou appartient à une autre filiale). */
    public Optional<RapportHebdo> rapport(Filiale f, long id) {
        return rapports.findById(id).filter(r -> r.getFiliale().equals(f.name()));
    }
}
