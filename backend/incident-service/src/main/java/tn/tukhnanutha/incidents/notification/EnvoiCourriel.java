package tn.tukhnanutha.incidents.notification;

/** Envoi d'un e-mail : SMTP en production (Mailpit en démonstration), doublure dans les tests. */
public interface EnvoiCourriel {

    /** @throws RuntimeException si le serveur refuse ou est injoignable */
    void envoyer(String adresse, String sujet, String corps);
}
