package tn.tukhnanutha.campagnes.service;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import tn.tukhnanutha.campagnes.commande.EnvoiCommandes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/** Configuration commune des tests : horloge réglable et service Commandes remplacé par une doublure en mémoire. */
@TestConfiguration
public class ConfigTestCampagnes {

    /** 10 novembre 2026, 09:00 à Tunis. */
    public static final Instant DEPART = Instant.parse("2026-11-10T08:00:00Z");

    @Bean
    @Primary
    HorlogeReglable horlogeTest() {
        return new HorlogeReglable(DEPART);
    }

    @Bean
    @Primary
    EnvoiFaux envoiTest() {
        return new EnvoiFaux();
    }

    @Bean
    @Primary
    PublicateurFaux publicateurTest() {
        return new PublicateurFaux();
    }

    /** Événements destinés au service Incidents, capturés en mémoire. */
    public static class PublicateurFaux implements tn.tukhnanutha.campagnes.kafka.PublicateurCampagnes {
        public final List<EvenementInterruption> evenements = new ArrayList<>();

        @Override
        public void publier(EvenementInterruption evenement) {
            evenements.add(evenement);
        }
    }

    /** Service Commandes simulé : mémorise les envois, peut refuser un Porteur ou être injoignable. */
    public static class EnvoiFaux implements EnvoiCommandes {
        public final List<String> envoyees = new ArrayList<>(); // « code:contenu »
        public final Set<String> refus = new HashSet<>();
        public boolean indisponible;
        public String statutRenvoye = "EXECUTEE";
        private final AtomicLong sequence = new AtomicLong(100);

        public void vider() {
            envoyees.clear();
            refus.clear();
            indisponible = false;
            statutRenvoye = "EXECUTEE";
        }

        @Override
        public CommandeEnvoyee changerContenu(String porteurCode, String contenuId) {
            if (indisponible) {
                throw new CommandesIndisponiblesException("Service Commandes injoignable", null);
            }
            if (refus.contains(porteurCode)) {
                throw new CommandeRefuseeException("Le Porteur " + porteurCode + " est hors ligne");
            }
            envoyees.add(porteurCode + ":" + contenuId);
            return new CommandeEnvoyee(sequence.incrementAndGet(), "ENVOYEE");
        }

        @Override
        public Optional<String> statut(long commandeId) {
            return Optional.of(statutRenvoye);
        }
    }
}
