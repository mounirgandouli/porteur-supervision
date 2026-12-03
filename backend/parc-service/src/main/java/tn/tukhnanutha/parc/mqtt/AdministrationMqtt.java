package tn.tukhnanutha.parc.mqtt;

import java.util.Set;

/** Administration du broker (plugin dynamic-security). Toute erreur du broker devient BrokerIndisponibleException. */
public interface AdministrationMqtt {
    /** Crée le compte du Porteur ou aligne son mot de passe et son rôle (idempotent). */
    void assurer(String code, String motDePasse);

    /** Supprime le compte s'il existe (idempotent). */
    void supprimer(String code);

    /** Tous les noms de comptes connus du broker (une seule requête). */
    Set<String> lister();

    /** Réapplique les rôles et les ACL de {@code mqtt/roles.json} sans effacer le volume du broker. */
    void resynchroniserRoles();
}
