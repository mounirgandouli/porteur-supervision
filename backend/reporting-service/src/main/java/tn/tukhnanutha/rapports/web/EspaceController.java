package tn.tukhnanutha.rapports.web;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.tukhnanutha.rapports.domaine.Filiale;
import tn.tukhnanutha.rapports.domaine.Periode;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.EspaceDto;
import tn.tukhnanutha.rapports.export.EspaceExcel;
import tn.tukhnanutha.rapports.export.EspacePdf;
import tn.tukhnanutha.rapports.securite.VisibiliteRapports;
import tn.tukhnanutha.rapports.service.EspacesService;
import tn.tukhnanutha.rapports.service.ParametresInvalidesException;
import tn.tukhnanutha.rapports.service.RapportsHebdomadaires;
import tn.tukhnanutha.rapports.service.RessourceIntrouvableException;
import tn.tukhnanutha.rapports.stockage.RapportHebdo;
import tn.tukhnanutha.rapports.stockage.ResumeRapportHebdo;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * Espace d'une filiale et ses rapports. Un responsable obtient toujours sa propre filiale (le paramètre « filiale »
 * est ignoré) ; ADMIN et DIRECTION choisissent la filiale ; les autres rôles sont refusés par SecuriteConfig.
 */
@RestController
@RequestMapping("/api/rapports")
public class EspaceController {

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final EspacesService espaces;
    private final RapportsHebdomadaires hebdomadaires;
    private final VisibiliteRapports visibilite;
    private final EspacePdf pdf;
    private final EspaceExcel excel;

    public EspaceController(EspacesService espaces, RapportsHebdomadaires hebdomadaires, VisibiliteRapports visibilite,
                            EspacePdf pdf, EspaceExcel excel) {
        this.espaces = espaces;
        this.hebdomadaires = hebdomadaires;
        this.visibilite = visibilite;
        this.pdf = pdf;
        this.excel = excel;
    }

    /** ?periode=AUJOURDHUI|SEPT_JOURS|TRENTE_JOURS|PERSONNALISEE (&debut=&fin=), &filiale= pour ADMIN/DIRECTION */
    @GetMapping("/espace")
    public EspaceDto espace(@RequestParam(required = false) String filiale,
                            @RequestParam(defaultValue = "SEPT_JOURS") Periode periode,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                            Authentication utilisateur) {
        return espaces.construire(filiale(filiale, utilisateur), periode, debut, fin);
    }

    /** Rapport de l'espace à la demande : ?format=pdf|xlsx et les paramètres de /espace. */
    @GetMapping("/espace/export")
    public ResponseEntity<byte[]> exporter(@RequestParam String format,
                                           @RequestParam(required = false) String filiale,
                                           @RequestParam(defaultValue = "SEPT_JOURS") Periode periode,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                                           Authentication utilisateur) {
        String f = format(format);
        EspaceDto e = espaces.construire(filiale(filiale, utilisateur), periode, debut, fin);
        String nom = "rapport-" + e.filiale().toLowerCase(Locale.ROOT).replace('_', '-') + "-"
                + e.debut().toString().substring(0, 10) + "." + f;
        return fichier(f, nom, f.equals("pdf") ? pdf.generer(e) : excel.generer(e));
    }

    /** Historique des rapports hebdomadaires de la filiale, les plus récents d'abord. */
    @GetMapping("/hebdomadaires")
    public List<ResumeRapportHebdo> hebdomadaires(@RequestParam(required = false) String filiale,
                                                  Authentication utilisateur) {
        return hebdomadaires.historique(filiale(filiale, utilisateur));
    }

    /** Un rapport hebdomadaire (?format=pdf|xlsx) ; celui d'une autre filiale répond 404. */
    @GetMapping("/hebdomadaires/{id}")
    public ResponseEntity<byte[]> hebdomadaire(@PathVariable long id, @RequestParam String format,
                                               @RequestParam(required = false) String filiale,
                                               Authentication utilisateur) {
        String f = format(format);
        RapportHebdo r = hebdomadaires.rapport(filiale(filiale, utilisateur), id)
                .orElseThrow(() -> new RessourceIntrouvableException("Rapport hebdomadaire introuvable"));
        String nom = "rapport-hebdo-" + r.getFiliale().toLowerCase(Locale.ROOT).replace('_', '-') + "-" + r.getDebut() + "." + f;
        return fichier(f, nom, f.equals("pdf") ? r.getPdf() : r.getXlsx());
    }

    private Filiale filiale(String demandee, Authentication utilisateur) {
        var propre = visibilite.filialeResponsable(utilisateur);
        if (propre.isPresent()) {
            return propre.get();
        }
        if (!visibilite.global(utilisateur)) {
            // y compris un responsable sans filiale (ou avec une filiale inconnue)
            throw new AccessDeniedException("Aucun espace filiale pour ce compte");
        }
        if (demandee == null || demandee.isBlank()) {
            throw new ParametresInvalidesException("Filiale obligatoire : TPUB, AEROLINK, ANEO, SPH_AIR, AXGEN, TPOT ou TDC");
        }
        return Filiale.depuis(demandee)
                .orElseThrow(() -> new ParametresInvalidesException("Filiale inconnue : " + demandee));
    }

    private static String format(String format) {
        String f = format.toLowerCase(Locale.ROOT);
        if (!f.equals("pdf") && !f.equals("xlsx")) {
            throw new ParametresInvalidesException("Format d'export attendu : pdf ou xlsx");
        }
        return f;
    }

    private static ResponseEntity<byte[]> fichier(String format, String nom, byte[] contenu) {
        return ResponseEntity.ok()
                .contentType(format.equals("pdf") ? MediaType.APPLICATION_PDF : XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nom).build().toString())
                .body(contenu);
    }
}
