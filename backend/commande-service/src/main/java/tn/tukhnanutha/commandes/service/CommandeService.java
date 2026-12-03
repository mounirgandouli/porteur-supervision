package tn.tukhnanutha.commandes.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tn.tukhnanutha.commandes.CommandesProperties;
import tn.tukhnanutha.commandes.depot.CommandeRepository;
import tn.tukhnanutha.commandes.domaine.Commande;
import tn.tukhnanutha.commandes.domaine.EtatPorteur;
import tn.tukhnanutha.commandes.domaine.OperationRefuseeException;
import tn.tukhnanutha.commandes.domaine.RegleCommande;
import tn.tukhnanutha.commandes.domaine.StatutCommande;
import tn.tukhnanutha.commandes.dto.CommandeDto;
import tn.tukhnanutha.commandes.dto.DemandeCommande;
import tn.tukhnanutha.commandes.mqtt.AccuseCommande;
import tn.tukhnanutha.commandes.mqtt.EnvoiCommandes;
import tn.tukhnanutha.commandes.mqtt.MessageCommande;
import tn.tukhnanutha.commandes.porteur.EtatPorteurs;

import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Cycle de vie des commandes. Trois sources modifient une commande en parallèle : l'envoi (requête HTTP),
 * les accusés MQTT et la vérification des expirations. Chaque modification passe donc par {@link #changer},
 * sous un verrou et dans sa propre transaction, puis le changement est diffusé (Kafka « commandes » et WebSocket)
 * une fois validé en base. Une seule instance du service : le verrou en mémoire suffit.
 */
@Service
public class CommandeService {

    private static final Logger log = LoggerFactory.getLogger(CommandeService.class);
    private static final TypeReference<Map<String, Object>> PARAMETRES = new TypeReference<>() {
    };
    private static final int LIMITE_MAX = 100;

    private final Object verrou = new Object();
    private final CommandeRepository depot;
    private final TransactionTemplate transactions;
    private final EnvoiCommandes envoi;
    private final EtatPorteurs etats;
    private final DiffusionCommandes diffusion;
    private final Clock horloge;
    private final CommandesProperties proprietes;
    private final ObjectMapper objectMapper;

    public CommandeService(CommandeRepository depot, TransactionTemplate transactions, EnvoiCommandes envoi,
                           EtatPorteurs etats, DiffusionCommandes diffusion, Clock horloge,
                           CommandesProperties proprietes, ObjectMapper objectMapper) {
        this.depot = depot;
        this.transactions = transactions;
        this.envoi = envoi;
        this.etats = etats;
        this.diffusion = diffusion;
        this.horloge = horloge;
        this.proprietes = proprietes;
        this.objectMapper = objectMapper;
    }

    /**
     * Vérifie la commande, l'enregistre (EN_ATTENTE) puis la publie au Porteur (ENVOYEE).
     * La commande est en base avant la publication : un accusé très rapide trouve toujours sa commande.
     *
     * @param jeton jeton de l'utilisateur, pour lire l'état du Porteur sur le service Télémétrie
     */
    public CommandeDto envoyer(DemandeCommande demande, String auteur, String jeton) {
        String code = demande.porteurCode().trim().toUpperCase(Locale.ROOT);
        Map<String, Object> parametres = RegleCommande.parametres(demande.type(), demande.parametres());
        EtatPorteur porteur = etats.trouver(code, jeton).orElseThrow(() -> new OperationRefuseeException(
                "Porteur " + code + " inconnu, retiré ou sans télémétrie"));
        RegleCommande.verifierApplicable(demande.type(), parametres, porteur);

        CommandeDto creee = enregistrer(new Commande(code, demande.type(), json(parametres), auteur, horloge.instant()));
        log.info("Commande {} {} {} pour {} par {}", creee.id(), demande.type(), parametres, code, auteur);
        try {
            envoi.envoyer(code, new MessageCommande(creee.id(), demande.type().name(), parametres, horloge.instant()));
        } catch (RuntimeException e) {
            log.warn("Commande {} non transmise à {} : {}", creee.id(), code, e.getMessage());
            return changer(creee.id(), c -> c.echouerEnvoi(horloge.instant(), "Envoi impossible : " + e.getMessage()));
        }
        return changer(creee.id(), c -> c.marquerEnvoyee(horloge.instant()));
    }

    /** Réponse d'un Porteur (thread MQTT) ; les réponses incohérentes ou tardives sont ignorées. */
    public void recevoirAccuse(String porteurCode, AccuseCommande accuse) {
        if (accuse.commandeId() == null || accuse.statut() == null) {
            log.warn("Accusé incomplet de {} ignoré", porteurCode);
            return;
        }
        Predicate<Commande> transition = switch (accuse.statut()) {
            case "ACCUSEE" -> c -> c.accuser(horloge.instant(), accuse.message());
            case "EXECUTEE" -> c -> c.terminer(true, horloge.instant(), accuse.message());
            case "ECHOUEE" -> c -> c.terminer(false, horloge.instant(), accuse.message());
            default -> null;
        };
        if (transition == null) {
            log.warn("Accusé de {} avec un statut inconnu ignoré : {}", porteurCode, accuse.statut());
            return;
        }
        synchronized (verrou) {
            Commande commande = depot.findById(accuse.commandeId()).orElse(null);
            if (commande == null || !commande.getPorteurCode().equals(porteurCode)) {
                log.warn("Accusé de {} pour une commande inconnue ({}) ignoré", porteurCode, accuse.commandeId());
                return;
            }
        }
        changer(accuse.commandeId(), transition);
    }

    /** EXPIREE : pas d'accusé sous commandes.delai-accuse, ou pas de résultat sous commandes.delai-execution. */
    @Scheduled(fixedDelayString = "${commandes.verification-expiration-ms}",
            initialDelayString = "${commandes.verification-expiration-ms}")
    public void expirer() {
        var enCours = depot.findByStatutIn(EnumSet.of(StatutCommande.EN_ATTENTE, StatutCommande.ENVOYEE,
                StatutCommande.ACCUSEE));
        for (Commande c : enCours) {
            CommandeDto apres = changer(c.getId(), commande -> commande.expirerSiEnRetard(horloge.instant(),
                    proprietes.delaiAccuse(), proprietes.delaiExecution()));
            if (apres.statut() == StatutCommande.EXPIREE) {
                log.info("Commande {} pour {} expirée : {}", apres.id(), apres.porteurCode(), apres.message());
            }
        }
    }

    /** Dernières commandes, d'un Porteur ou de tout le parc, les plus récentes d'abord. */
    public List<CommandeDto> lister(String porteurCode, int limite) {
        var page = PageRequest.of(0, Math.max(1, Math.min(limite, LIMITE_MAX)));
        List<Commande> commandes = porteurCode == null || porteurCode.isBlank()
                ? depot.findAllByOrderByCreeLeDescIdDesc(page)
                : depot.findByPorteurCodeOrderByCreeLeDescIdDesc(porteurCode.trim().toUpperCase(Locale.ROOT), page);
        return commandes.stream().map(this::dto).toList();
    }

    public CommandeDto trouver(Long id) {
        return depot.findById(id).map(this::dto).orElseThrow(() -> new CommandeIntrouvableException(id));
    }

    private CommandeDto enregistrer(Commande nouvelle) {
        CommandeDto dto;
        synchronized (verrou) {
            dto = transactions.execute(s -> dto(depot.save(nouvelle)));
        }
        diffusion.diffuser(dto);
        return dto;
    }

    /** Applique une transition ; diffuse la commande si son statut a changé. Renvoie l'état après coup. */
    private CommandeDto changer(Long id, Predicate<Commande> transition) {
        record Resultat(CommandeDto commande, boolean change) {
        }
        Resultat r;
        synchronized (verrou) {
            r = transactions.execute(s -> {
                Commande c = depot.findById(id).orElseThrow(() -> new CommandeIntrouvableException(id));
                boolean change = transition.test(c);
                return new Resultat(dto(change ? depot.save(c) : c), change);
            });
        }
        if (r.change()) {
            diffusion.diffuser(r.commande());
        }
        return r.commande();
    }

    private CommandeDto dto(Commande c) {
        Map<String, Object> parametres;
        try {
            parametres = objectMapper.readValue(c.getParametres(), PARAMETRES);
        } catch (JsonProcessingException e) {
            parametres = Map.of();
        }
        return new CommandeDto(c.getId(), c.getPorteurCode(), c.getType(), parametres, c.getStatut(), c.getAuteur(),
                c.getCreeLe(), c.getDateEnvoi(), c.getDateAccuse(), c.getDateFin(), c.getMessage());
    }

    private String json(Map<String, Object> parametres) {
        try {
            return objectMapper.writeValueAsString(parametres);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
