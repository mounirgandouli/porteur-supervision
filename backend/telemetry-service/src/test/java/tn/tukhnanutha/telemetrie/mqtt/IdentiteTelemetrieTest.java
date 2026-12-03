package tn.tukhnanutha.telemetrie.mqtt;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import tn.tukhnanutha.telemetrie.service.TelemetrieService;
import tn.tukhnanutha.telemetrie.dto.TelemetrieMessage;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class IdentiteTelemetrieTest {
    @Test void unPorteurNePeutPasUsurperLeCodeDansLeCorpsDuMessage() {
        List<String> enregistres = new ArrayList<>();
        TelemetrieService service = new TelemetrieService(null,null,null,null,null,null,null) {
            @Override public boolean enregistrer(TelemetrieMessage message) {
                enregistres.add(message.porteurCode()); return true;
            }
        };
        AbonneMqtt abonne = new AbonneMqtt(new MqttProperties(false, "tcp://broker:1883", "test",
            "porteurs/+/telemetry", "simulateur/pannes", 1), service, new ObjectMapper());
        abonne.traiter("porteurs/TN-SOU-001/telemetry",
            "{\"porteurCode\":\"TN-SFX-002\"}".getBytes(StandardCharsets.UTF_8));
        assertTrue(enregistres.isEmpty());
        abonne.traiter("porteurs/TN-SOU-001/telemetry",
            "{\"porteurCode\":\"TN-SOU-001\"}".getBytes(StandardCharsets.UTF_8));
        assertEquals(List.of("TN-SOU-001"), enregistres);
        abonne.stop();
    }
}
