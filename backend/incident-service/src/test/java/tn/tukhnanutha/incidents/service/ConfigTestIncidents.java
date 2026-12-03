package tn.tukhnanutha.incidents.service;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import tn.tukhnanutha.incidents.dto.IncidentDto;
import tn.tukhnanutha.incidents.kafka.PublicateurIncidents;
import tn.tukhnanutha.incidents.notification.AnnuaireDestinataires;
import tn.tukhnanutha.incidents.notification.Destinataire;
import tn.tukhnanutha.incidents.notification.EnvoiCourriel;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Configuration commune aux tests : horloge réglable, Kafka, annuaire et SMTP remplacés par des doublures en mémoire. */
@TestConfiguration
public class ConfigTestIncidents {

    public static final Instant DEPART = Instant.parse("2026-11-04T10:00:00Z");

    @Bean
    @Primary
    HorlogeReglable horlogeTest() {
        return new HorlogeReglable(DEPART);
    }

    @Bean
    @Primary
    PublicateurMemoire publicateurTest() {
        return new PublicateurMemoire();
    }

    @Bean
    @Primary
    AnnuaireFaux annuaireTest() {
        return new AnnuaireFaux();
    }

    @Bean
    @Primary
    CourrielFaux courrielTest() {
        return new CourrielFaux();
    }

    public static class PublicateurMemoire implements PublicateurIncidents {
        public final List<IncidentDto> publies = new ArrayList<>();

        @Override
        public synchronized void publier(IncidentDto incident) {
            publies.add(incident);
        }

        public synchronized IncidentDto dernier() {
            return publies.isEmpty() ? null : publies.get(publies.size() - 1);
        }
    }

    /** Annuaire des destinataires : comptes de démo, avec une panne simulable. */
    public static class AnnuaireFaux implements AnnuaireDestinataires {
        public volatile RuntimeException panne;
        public final List<Destinataire> comptes = new ArrayList<>();

        public AnnuaireFaux() {
            reinitialiser();
        }

        public final synchronized void reinitialiser() {
            panne = null;
            comptes.clear();
            comptes.add(new Destinataire("operateur", "Omar Opérateur", "operateur@demo.tukhnanutha.tn", "OPERATEUR", null));
            comptes.add(new Destinataire("operateur2", "Olfa Opératrice", "operateur2@demo.tukhnanutha.tn", "OPERATEUR", null));
            comptes.add(new Destinataire("sans.adresse", "Sans Adresse", null, "OPERATEUR", null));
            comptes.add(new Destinataire("resp.tpot", "Talel Responsable TPOT", "resp.tpot@demo.tukhnanutha.tn", "RESPONSABLE_FILIALE", "TPOT"));
            comptes.add(new Destinataire("resp.tpub", "Rania Responsable TPUB", "resp.tpub@demo.tukhnanutha.tn", "RESPONSABLE_FILIALE", "TPUB"));
            comptes.add(new Destinataire("direction", "Dalila Direction", "direction@demo.tukhnanutha.tn", "DIRECTION", null));
        }

        @Override
        public synchronized List<Destinataire> destinataires(String role, String filiale) {
            if (panne != null) {
                throw panne;
            }
            return comptes.stream().filter(c -> c.role().equals(role))
                    .filter(c -> filiale == null || filiale.equals(c.filiale())).toList();
        }
    }

    /** SMTP : mémorise les e-mails envoyés, avec des adresses en panne simulables. */
    public static class CourrielFaux implements EnvoiCourriel {
        public record Envoi(String adresse, String sujet, String corps) {
        }

        public final List<Envoi> envoyes = new ArrayList<>();
        public final Set<String> adressesRefusees = new HashSet<>();

        public synchronized void vider() {
            envoyes.clear();
            adressesRefusees.clear();
        }

        @Override
        public synchronized void envoyer(String adresse, String sujet, String corps) {
            if (adressesRefusees.contains(adresse)) {
                throw new IllegalStateException("SMTP refuse " + adresse);
            }
            envoyes.add(new Envoi(adresse, sujet, corps));
        }

        public synchronized List<String> adresses() {
            return envoyes.stream().map(Envoi::adresse).toList();
        }
    }
}
