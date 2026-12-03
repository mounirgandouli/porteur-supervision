package tn.tukhnanutha.parc.mqtt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tn.tukhnanutha.parc.depot.PorteurRepository;
import tn.tukhnanutha.parc.domaine.StatutParc;
import tn.tukhnanutha.parc.service.PorteurIntrouvableException;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Secrets MQTT des Porteurs (chiffrés en base) et comptes correspondants sur le broker. {@code comptesBroker} est la
 * mémoire des comptes connus pour exister : la réconciliation ne traite que les écarts avec la base.
 */
@Service
public class ProvisionnementMqtt {
    private static final Logger log = LoggerFactory.getLogger(ProvisionnementMqtt.class);
    private final IdentifiantsMqttRepository identifiants;
    private final CoffreMqtt coffre;
    private final AdministrationMqtt broker;
    private final PorteurRepository porteurs;
    private final Set<String> comptesBroker = ConcurrentHashMap.newKeySet();
    private final ConcurrentMap<String, Object> verrous = new ConcurrentHashMap<>();

    public ProvisionnementMqtt(IdentifiantsMqttRepository identifiants, CoffreMqtt coffre, AdministrationMqtt broker,
            PorteurRepository porteurs) {
        this.identifiants = identifiants; this.coffre = coffre; this.broker = broker; this.porteurs = porteurs;
    }

    /**
     * Génère et enregistre le secret (dans la transaction de l'appelant). Le compte du broker est créé juste après
     * le commit, sans attendre la réconciliation ; un échec est repris par elle.
     */
    public String creer(String code) {
        String secret = coffre.generer();
        identifiants.save(new IdentifiantMqtt(code, coffre.chiffrer(code, secret)));
        Runnable creation = () -> {
            try { assurerCompte(code); }
            catch (RuntimeException e) { log.warn("Compte MQTT de {} différé ({}) : la réconciliation le créera", code, e.getClass().getSimpleName()); }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { creation.run(); }
            });
        } else {
            creation.run();
        }
        return secret;
    }

    /** Crée un secret pour un Porteur existant qui n'en a pas (migration). Idempotent. */
    @Transactional
    public void creerSiAbsent(String code) {
        if (!identifiants.existsById(code)) identifiants.save(new IdentifiantMqtt(code, coffre.chiffrer(code, coffre.generer())));
    }

    /** Aligne le compte du broker sur le secret en base ; aucun verrou de base n'est tenu pendant l'appel. */
    public void assurerCompte(String code) {
        synchronized (verrous.computeIfAbsent(code, c -> new Object())) {
            var identifiant = identifiants.findById(code).orElse(null);
            if (identifiant == null || identifiant.getSecretChiffre() == null) return;
            boolean retire = porteurs.findById(code).map(p -> p.getStatut() == StatutParc.RETIRE).orElse(true);
            if (retire) return;
            broker.assurer(code, coffre.dechiffrer(code, identifiant.getSecretChiffre()));
            identifiants.marquerAlignee(code);
            comptesBroker.add(code);
        }
    }

    /** Supprime seulement le compte du broker (la base dit déjà que le Porteur est retiré). */
    public void revoquerCompte(String code) {
        synchronized (verrous.computeIfAbsent(code, c -> new Object())) {
            broker.supprimer(code);
            comptesBroker.remove(code);
        }
    }

    public void revoquer(String code) {
        var identifiant = identifiants.verrouiller(code).orElse(null);
        revoquerCompte(code); // Révocation confirmée avant d'accepter le retrait.
        if (identifiant != null) identifiant.revoquer();
        else identifiants.save(new IdentifiantMqtt(code, null));
    }

    @Transactional
    public AccesMqtt lire(String code) {
        var identifiant = identifiants.verrouiller(code)
                .filter(i -> i.getSecretChiffre() != null).orElseThrow(() -> new PorteurIntrouvableException(code));
        return new AccesMqtt(code, coffre.dechiffrer(code, identifiant.getSecretChiffre()));
    }

    /** Rechiffre avec la clé courante tout secret écrit avec une ancienne clé (rotation). Renvoie le nombre traité. */
    @Transactional
    public int rechiffrerTout() {
        int traites = 0;
        for (var identifiant : identifiants.findAll()) {
            String chiffre = identifiant.getSecretChiffre();
            if (chiffre == null || coffre.estAJour(chiffre)) continue;
            try {
                String code = identifiant.getCode();
                identifiant.remplacerSecretChiffre(coffre.chiffrer(code, coffre.dechiffrer(code, chiffre)));
                traites++;
            } catch (RuntimeException e) {
                log.error("Rechiffrement impossible pour {} : clé de version {} absente ou secret corrompu",
                        identifiant.getCode(), coffre.versionDe(chiffre));
            }
        }
        return traites;
    }

    public boolean compteConnu(String code) { return comptesBroker.contains(code); }
    public Set<String> comptesConnus() { return Set.copyOf(comptesBroker); }
    public void reinitialiserComptesConnus() { comptesBroker.clear(); }
    public void marquerCompte(String code) { comptesBroker.add(code); }

    public record AccesMqtt(String utilisateur, String motDePasse) {
        @Override public String toString() { return "AccesMqtt[confidentiel]"; }
    }
}
