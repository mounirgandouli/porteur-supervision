package tn.tukhnanutha.commandes.web;

import tn.tukhnanutha.commandes.domaine.EtatPorteur;
import tn.tukhnanutha.commandes.dto.CommandeDto;
import tn.tukhnanutha.commandes.kafka.PublicateurCommandes;
import tn.tukhnanutha.commandes.mqtt.EnvoiCommandes;
import tn.tukhnanutha.commandes.mqtt.MessageCommande;
import tn.tukhnanutha.commandes.porteur.EtatPorteurs;
import tn.tukhnanutha.commandes.porteur.ServiceIndisponibleException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/** Faux en mémoire des dépendances externes (MQTT, service Télémétrie, Kafka). */
final class Faux {

    private Faux() {
    }

    /** Envoi MQTT : garde les commandes publiées ; peut simuler un broker en panne ou un accusé immédiat. */
    static class Envoi implements EnvoiCommandes {
        final List<String> envoyees = new CopyOnWriteArrayList<>();
        volatile boolean brokerEnPanne;
        /** Appelé pendant la publication (pour simuler un Porteur qui répond avant la fin de l'envoi). */
        volatile BiConsumer<String, MessageCommande> pendantLEnvoi = (code, message) -> {
        };

        @Override
        public void envoyer(String porteurCode, MessageCommande message) {
            if (brokerEnPanne) {
                throw new IllegalStateException("broker MQTT tcp://localhost:1 non connecté");
            }
            envoyees.add(porteurCode + " " + message.commandeId() + " " + message.type() + " " + message.parametres());
            pendantLEnvoi.accept(porteurCode, message);
        }

        void vider() {
            envoyees.clear();
            brokerEnPanne = false;
            pendantLEnvoi = (code, message) -> {
            };
        }
    }

    /** État des Porteurs tel que le renverrait le service Télémétrie. */
    static class Etats implements EtatPorteurs {
        final Map<String, EtatPorteur> porteurs = new ConcurrentHashMap<>();
        volatile String dernierJeton;
        volatile boolean indisponible;

        @Override
        public Optional<EtatPorteur> trouver(String code, String jeton) {
            dernierJeton = jeton;
            if (indisponible) {
                throw new ServiceIndisponibleException("Service Télémétrie injoignable", null);
            }
            return Optional.ofNullable(porteurs.get(code));
        }

        void poser(String code, String type, String statut, String statutParc) {
            porteurs.put(code, new EtatPorteur(code, type, statut, statutParc));
        }

        void vider() {
            porteurs.clear();
            dernierJeton = null;
            indisponible = false;
        }
    }

    /** Topic Kafka « commandes ». */
    static class Publicateur implements PublicateurCommandes {
        final List<CommandeDto> publiees = new CopyOnWriteArrayList<>();

        @Override
        public void publier(CommandeDto commande) {
            publiees.add(commande);
        }

        List<String> statuts(Long id) {
            return publiees.stream().filter(c -> c.id().equals(id)).map(c -> c.statut().name()).toList();
        }
    }
}
