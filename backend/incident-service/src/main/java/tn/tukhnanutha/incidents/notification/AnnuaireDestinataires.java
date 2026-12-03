package tn.tukhnanutha.incidents.notification;

import java.util.List;

/** Source des destinataires d'une escalade : le service Utilisateurs en production, une doublure dans les tests. */
public interface AnnuaireDestinataires {

    /**
     * Comptes actifs ayant ce rôle (et cette filiale si elle est donnée), avec ou sans adresse e-mail.
     *
     * @throws RuntimeException si l'annuaire est injoignable ou refuse l'appel (la passe d'envoi sera reprise)
     */
    List<Destinataire> destinataires(String role, String filiale);
}
