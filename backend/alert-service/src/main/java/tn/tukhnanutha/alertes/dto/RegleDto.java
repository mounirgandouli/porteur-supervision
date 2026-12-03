package tn.tukhnanutha.alertes.dto;

import tn.tukhnanutha.alertes.domaine.Metrique;
import tn.tukhnanutha.alertes.domaine.Operateur;
import tn.tukhnanutha.alertes.domaine.RegleAlerte;
import tn.tukhnanutha.alertes.domaine.Severite;

/** @param condition lisible, ex. « < 20 % » (vide pour une métrique booléenne) */
public record RegleDto(
        Long id,
        String nom,
        Metrique metrique,
        Operateur operateur,
        double seuil,
        Severite severite,
        boolean active,
        String condition
) {
    public static RegleDto depuis(RegleAlerte r) {
        return new RegleDto(r.getId(), r.getNom(), r.getMetrique(), r.getOperateur(), r.getSeuil(), r.getSeverite(),
                r.isActive(), r.condition());
    }
}
