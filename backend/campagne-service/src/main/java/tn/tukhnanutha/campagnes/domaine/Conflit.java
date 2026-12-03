package tn.tukhnanutha.campagnes.domaine;

import java.util.List;

/**
 * Conflit avec une autre campagne : écrans en commun (codes triés) et créneaux qui se chevauchent
 * (libellés « 18:00–20:00 »).
 */
public record Conflit(Long campagneId, String titre, List<String> ecrans, List<String> creneaux) {
}
