package tn.tukhnanutha.incidents.domaine;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConfigurationSlaTest {

    @Test
    void lesValeursParDefautSontCellesDuCahierDesCharges() {
        ConfigurationSla c = ConfigurationSla.parDefaut();
        assertThat(c.delais(Priorite.CRITIQUE)).isEqualTo(new DelaisSla(15, 240));
        assertThat(c.delais(Priorite.HAUTE)).isEqualTo(new DelaisSla(30, 480));
        assertThat(c.delais(Priorite.MOYENNE)).isEqualTo(new DelaisSla(120, 1440));
        assertThat(c.delais(Priorite.BASSE)).isEqualTo(new DelaisSla(480, 4320));
    }

    @Test
    void modifierUnePrioriteNeToucheQueCelleLa() {
        ConfigurationSla base = ConfigurationSla.parDefaut();
        ConfigurationSla modifiee = base.avec(Priorite.CRITIQUE, new DelaisSla(5, 60));
        assertThat(modifiee.delais(Priorite.CRITIQUE)).isEqualTo(new DelaisSla(5, 60));
        assertThat(modifiee.delais(Priorite.HAUTE)).isEqualTo(base.delais(Priorite.HAUTE));
        assertThat(base.delais(Priorite.CRITIQUE)).isEqualTo(new DelaisSla(15, 240)); // immuable
    }

    @Test
    void lesDelaisInvalidesSontRefuses() {
        assertThatThrownBy(() -> new DelaisSla(0, 60)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DelaisSla(30, 30)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DelaisSla(60, 30)).isInstanceOf(IllegalArgumentException.class);
    }
}
