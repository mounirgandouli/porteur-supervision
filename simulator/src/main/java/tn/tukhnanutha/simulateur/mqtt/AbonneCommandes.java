package tn.tukhnanutha.simulateur.mqtt;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.simulateur.MoteurSimulation;
import tn.tukhnanutha.simulateur.config.SimulateurProperties;
import java.util.concurrent.*;

/** Les commandes et accusés utilisent exclusivement la connexion du Porteur concerné. */
@Component
public class AbonneCommandes {
    private final ScheduledExecutorService executeur = Executors.newSingleThreadScheduledExecutor();
    public AbonneCommandes(PublicateurMqtt mqtt, SimulateurProperties proprietes,
            MoteurSimulation moteur, ObjectMapper json) {
        ExecutionCommandes execution = new ExecutionCommandes(moteur,
            (delai, tache) -> executeur.schedule(tache, delai, TimeUnit.MILLISECONDS), proprietes.dureeRedemarrageMs());
        mqtt.recevoirCommandes((topic, charge) -> executeur.execute(() -> {
            try {
                String code = topic.split("/")[1];
                execution.recevoir(code, json.readValue(charge, CommandeRecue.class), mqtt::accuser);
            } catch (Exception e) {
                org.slf4j.LoggerFactory.getLogger(getClass()).warn("Commande MQTT illisible ignorée");
            }
        }));
    }
    @PreDestroy public void fermer() { executeur.shutdownNow(); }
}
