package tn.tukhnanutha.commandes.porteur;

import tn.tukhnanutha.commandes.domaine.EtatPorteur;

import java.util.Optional;

/** État courant d'un Porteur, lu là où il est calculé (service Télémétrie). */
public interface EtatPorteurs {

    /**
     * @param jeton jeton de l'utilisateur, transmis tel quel (le service Télémétrie applique ses propres droits)
     * @return vide si le Porteur est inconnu, retiré ou n'a jamais envoyé de mesure
     * @throws ServiceIndisponibleException si le service Télémétrie ne répond pas
     */
    Optional<EtatPorteur> trouver(String code, String jeton);
}
