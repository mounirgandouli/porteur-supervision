package tn.tukhnanutha.incidents.domaine;

/** État de l'envoi des e-mails d'un palier d'escalade. */
public enum StatutNotification {
    A_ENVOYER,
    ENVOYEE,
    /** Abandonné après le nombre maximal d'essais (l'escalade, elle, a eu lieu et reste visible dans l'incident). */
    ECHEC,
    /** Aucun compte du rôle visé n'a d'adresse e-mail : journalisé, rien n'est envoyé. */
    SANS_DESTINATAIRE
}
