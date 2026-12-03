package tn.tukhnanutha.incidents.domaine;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PerimetreIncidentsTest {

    private static final Set<String> BATTERIE = Set.of("BATTERIE_PCT");
    private static final Set<String> ECRAN_ET_DEBIT = Set.of("ECRAN_ACTIF", "DEBIT_MBPS");
    private static final Set<String> AUCUN = Set.of();

    @Test
    void toutVoitToutEtAucuneNeVoitRien() {
        assertThat(PerimetreIncidents.TOUT.voit(BATTERIE, AUCUN)).isTrue();
        assertThat(PerimetreIncidents.AUCUNE.voit(BATTERIE, Set.of("technicien"))).isFalse();
        assertThat(PerimetreIncidents.AUCUNE.metriqueVisible("BATTERIE_PCT")).isFalse();
    }

    @Test
    void tpotVoitToutLesAutresFilialesVoientLeursMetriques() {
        assertThat(PerimetreIncidents.filiale(Filiale.TPOT)).isSameAs(PerimetreIncidents.TOUT);

        PerimetreIncidents tpub = PerimetreIncidents.filiale(Filiale.TPUB);
        assertThat(tpub.voit(ECRAN_ET_DEBIT, AUCUN)).isTrue();
        assertThat(tpub.voit(BATTERIE, AUCUN)).isFalse();
        assertThat(tpub.metriqueVisible("ECRAN_ACTIF")).isTrue();
        assertThat(tpub.metriqueVisible("DEBIT_MBPS")).isFalse();
        assertThat(tpub.masqueTextesAlertes()).isTrue();

        assertThat(PerimetreIncidents.filiale(Filiale.AEROLINK).voit(Set.of("HORS_LIGNE"), AUCUN)).isTrue();
        assertThat(PerimetreIncidents.filiale(Filiale.SPH_AIR).voit(BATTERIE, AUCUN)).isTrue();
        assertThat(PerimetreIncidents.filiale(Filiale.AXGEN).voit(BATTERIE, AUCUN)).isTrue();
        assertThat(PerimetreIncidents.filiale(Filiale.ANEO).voit(Set.of("TEMPERATURE_C"), AUCUN)).isTrue();
    }

    @Test
    void tdcNaAucuneMetriqueDoncAucunIncident() {
        assertThat(PerimetreIncidents.filiale(Filiale.TDC).voit(BATTERIE, AUCUN)).isFalse();
        assertThat(PerimetreIncidents.filiale(Filiale.TDC).voit(ECRAN_ET_DEBIT, AUCUN)).isFalse();
    }

    @Test
    void leTechnicienNeVoitQueSesIncidentsSansIdentifiantsDAlerte() {
        PerimetreIncidents p = PerimetreIncidents.technicien("technicien");
        assertThat(p.voit(BATTERIE, Set.of("technicien", "autre"))).isTrue();
        assertThat(p.voit(BATTERIE, Set.of("autre"))).isFalse();
        assertThat(p.voit(BATTERIE, AUCUN)).isFalse();
        assertThat(p.masqueIdentifiants()).isTrue();
        assertThat(p.masqueTextesAlertes()).isFalse();
        assertThat(p.metriqueVisible("BATTERIE_PCT")).isTrue(); // les motifs restent lisibles
    }

    @Test
    void unTechnicienSansIdentifiantNeVoitRien() {
        assertThat(PerimetreIncidents.technicien(" ")).isSameAs(PerimetreIncidents.AUCUNE);
        assertThat(PerimetreIncidents.technicien(null)).isSameAs(PerimetreIncidents.AUCUNE);
    }
}
