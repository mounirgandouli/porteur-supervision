package tn.tukhnanutha.rapports.web;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.tukhnanutha.rapports.domaine.Periode;
import tn.tukhnanutha.rapports.dto.IndicateursDto;
import tn.tukhnanutha.rapports.export.RapportExcel;
import tn.tukhnanutha.rapports.export.RapportPdf;
import tn.tukhnanutha.rapports.securite.VisibiliteRapports;
import tn.tukhnanutha.rapports.service.IndicateursService;
import tn.tukhnanutha.rapports.service.IndicateursService.Requete;
import tn.tukhnanutha.rapports.service.ParametresInvalidesException;

import java.time.LocalDate;
import java.util.Locale;

/** Indicateurs du tableau de bord et exports, dans le périmètre de l'utilisateur. */
@RestController
@RequestMapping("/api/rapports")
public class RapportController {

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final IndicateursService service;
    private final VisibiliteRapports visibilite;
    private final RapportPdf pdf;
    private final RapportExcel excel;

    public RapportController(IndicateursService service, VisibiliteRapports visibilite, RapportPdf pdf,
                             RapportExcel excel) {
        this.service = service;
        this.visibilite = visibilite;
        this.pdf = pdf;
        this.excel = excel;
    }

    /** ?periode=AUJOURDHUI|SEPT_JOURS|TRENTE_JOURS|PERSONNALISEE (&debut=&fin= AAAA-MM-JJ), &ville=, &type= */
    @GetMapping("/indicateurs")
    public IndicateursDto indicateurs(@RequestParam(defaultValue = "SEPT_JOURS") Periode periode,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                                      @RequestParam(required = false) String ville,
                                      @RequestParam(required = false) String type,
                                      Authentication utilisateur) {
        return service.calculer(new Requete(periode, debut, fin, ville, type), visibilite.perimetre(utilisateur));
    }

    /** Même indicateurs, en pièce jointe : ?format=pdf|xlsx et les mêmes filtres. */
    @GetMapping("/export")
    public ResponseEntity<byte[]> exporter(@RequestParam String format,
                                           @RequestParam(defaultValue = "SEPT_JOURS") Periode periode,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                                           @RequestParam(required = false) String ville,
                                           @RequestParam(required = false) String type,
                                           Authentication utilisateur) {
        String f = format.toLowerCase(Locale.ROOT);
        if (!f.equals("pdf") && !f.equals("xlsx")) {
            throw new ParametresInvalidesException("Format d'export attendu : pdf ou xlsx");
        }
        IndicateursDto d = service.calculer(new Requete(periode, debut, fin, ville, type), visibilite.perimetre(utilisateur));
        byte[] contenu = f.equals("pdf") ? pdf.generer(d) : excel.generer(d);
        String nom = "rapport-" + d.periode().code().name().toLowerCase(Locale.ROOT).replace('_', '-') + "-"
                + d.periode().debut().toString().substring(0, 10) + "." + f;
        return ResponseEntity.ok()
                .contentType(f.equals("pdf") ? MediaType.APPLICATION_PDF : XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nom).build().toString())
                .body(contenu);
    }
}
