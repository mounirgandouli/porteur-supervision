package tn.tukhnanutha.parc.mqtt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.parc.depot.PorteurRepository;
import tn.tukhnanutha.parc.domaine.StatutParc;

import java.util.HashSet;
import java.util.Set;

/**
 * Réconciliation base ↔ broker. Un tour COMPLET (démarrage ou demande explicite) : rôles et ACL, rechiffrement des
 * secrets, liste des comptes du broker puis alignement. Ensuite, chaque tour ne traite que les ÉCARTS : un compte
 * attendu mais inconnu, ou un compte connu d'un Porteur retiré. Quand rien n'a changé, le broker n'est pas sollicité.
 * Une seule connexion d'administration est utilisée et aucun verrou de ligne n'est tenu pendant les appels au broker.
 */
@ConditionalOnProperty(name = "mqtt.provisionnement.enabled", havingValue = "true", matchIfMissing = true)
@Component
public class ReconciliationMqtt {
    private static final Logger log = LoggerFactory.getLogger(ReconciliationMqtt.class);
    private final PorteurRepository porteurs;
    private final IdentifiantsMqttRepository identifiants;
    private final ProvisionnementMqtt provisionnement;
    private final AdministrationMqtt broker;
    private volatile boolean complet;

    public ReconciliationMqtt(PorteurRepository porteurs, IdentifiantsMqttRepository identifiants,
            ProvisionnementMqtt provisionnement, AdministrationMqtt broker) {
        this.porteurs = porteurs; this.identifiants = identifiants; this.provisionnement = provisionnement;
        this.broker = broker;
    }

    /** @param assures comptes créés/alignés ; @param revoques comptes supprimés ; @param rechiffres secrets rechiffrés */
    public record Bilan(boolean complet, int assures, int revoques, int rechiffres) {}

    @Scheduled(fixedDelayString = "${mqtt.provisionnement.periode-ms:10000}", initialDelay = 2000)
    public void synchroniser() {
        try {
            if (!complet) passeComplete(); else traiterEcarts();
        } catch (BrokerIndisponibleException e) {
            log.warn("Broker MQTT indisponible : réconciliation reprise au prochain tour");
        } catch (RuntimeException e) {
            log.warn("Réconciliation MQTT interrompue ({})", e.getClass().getSimpleName());
        }
    }

    /** Tour complet, aussi déclenché à la demande (POST /api/parc/mqtt/resynchronisation). */
    public synchronized Bilan passeComplete() { return passeComplete(false); }

    /**
     * @param forcer réaligne le mot de passe de TOUS les comptes (le broker coupe alors les sessions ouvertes) ;
     *               sinon seuls les comptes absents du broker ou jamais alignés sont traités.
     */
    public synchronized Bilan passeComplete(boolean forcer) {
        broker.resynchroniserRoles();
        int rechiffres = provisionnement.rechiffrerTout();
        Set<String> existants = broker.lister();
        Set<String> revoquesAttendus = new HashSet<>(porteurs.codesParStatut(StatutParc.RETIRE));
        revoquesAttendus.addAll(identifiants.codesRevoques());
        Set<String> alignes = new HashSet<>(identifiants.codesAlignes());
        provisionnement.reinitialiserComptesConnus();
        int revoques = 0, assures = 0;
        for (String code : revoquesAttendus) {
            if (existants.contains(code)) { provisionnement.revoquerCompte(code); revoques++; }
        }
        for (String code : porteurs.codesSaufStatut(StatutParc.RETIRE)) {
            provisionnement.creerSiAbsent(code);
            if (!forcer && existants.contains(code) && alignes.contains(code)) {
                provisionnement.marquerCompte(code); // déjà en place : ne pas couper la session du Porteur
                continue;
            }
            provisionnement.assurerCompte(code);
            assures++;
        }
        complet = true;
        log.info("Réconciliation MQTT complète : {} comptes alignés, {} révoqués, {} secrets rechiffrés",
                assures, revoques, rechiffres);
        return new Bilan(true, assures, revoques, rechiffres);
    }

    /** Tour incrémental : uniquement les écarts. */
    public synchronized Bilan traiterEcarts() {
        int assures = 0, revoques = 0;
        Set<String> connus = provisionnement.comptesConnus();
        for (String code : porteurs.codesSaufStatut(StatutParc.RETIRE)) {
            if (connus.contains(code)) continue;
            provisionnement.creerSiAbsent(code);
            provisionnement.assurerCompte(code);
            assures++;
        }
        if (!connus.isEmpty()) {
            Set<String> aRevoquer = new HashSet<>(porteurs.codesParStatut(StatutParc.RETIRE));
            aRevoquer.addAll(identifiants.codesRevoques());
            for (String code : connus) {
                if (aRevoquer.contains(code)) { provisionnement.revoquerCompte(code); revoques++; }
            }
        }
        if (assures > 0 || revoques > 0) {
            log.info("Réconciliation MQTT : {} comptes créés, {} révoqués", assures, revoques);
        }
        return new Bilan(false, assures, revoques, 0);
    }
}
