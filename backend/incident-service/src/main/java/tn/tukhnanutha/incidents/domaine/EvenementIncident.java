package tn.tukhnanutha.incidents.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import java.time.Instant;

/** Ligne de la chronologie d'un incident ; l'auteur vaut « système » pour les changements automatiques. */
@Embeddable
public record EvenementIncident(Instant instant, @Enumerated(EnumType.STRING) TypeEvenement type, String auteur,
                                @Column(length = 1000) String detail) {
}
