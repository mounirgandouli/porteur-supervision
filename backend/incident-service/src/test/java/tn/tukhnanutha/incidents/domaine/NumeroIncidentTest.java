package tn.tukhnanutha.incidents.domaine;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NumeroIncidentTest {

    @Test
    void formatLisible() {
        assertThat(NumeroIncident.formater(1)).isEqualTo("INC-0001");
        assertThat(NumeroIncident.formater(42)).isEqualTo("INC-0042");
        assertThat(NumeroIncident.formater(9999)).isEqualTo("INC-9999");
        assertThat(NumeroIncident.formater(10000)).isEqualTo("INC-10000");
    }

    @Test
    void sequenceInvalide() {
        assertThatThrownBy(() -> NumeroIncident.formater(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
