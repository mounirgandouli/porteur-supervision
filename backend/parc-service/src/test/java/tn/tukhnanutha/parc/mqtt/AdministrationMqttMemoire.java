package tn.tukhnanutha.parc.mqtt;

import org.springframework.context.annotation.Configuration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Faux broker en mémoire qui garde la trace de chaque appel (jamais de secret dans les traces). */
@Configuration
public class AdministrationMqttMemoire implements AdministrationMqtt {
    public final Map<String, String> clients = new ConcurrentHashMap<>();
    public final List<String> appels = new CopyOnWriteArrayList<>();
    public volatile int resynchronisations;
    public volatile boolean indisponible;

    private void controler() { if (indisponible) throw new BrokerIndisponibleException(); }
    public void assurer(String code, String motDePasse) {
        controler(); appels.add("assurer " + code); clients.put(code, motDePasse);
    }
    public void supprimer(String code) { controler(); appels.add("supprimer " + code); clients.remove(code); }
    public Set<String> lister() { controler(); appels.add("lister"); return Set.copyOf(clients.keySet()); }
    public void resynchroniserRoles() { controler(); appels.add("roles"); resynchronisations++; }
}
