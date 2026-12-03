package tn.tukhnanutha.commandes.domaine;

/** EN_ATTENTE → ENVOYEE → ACCUSEE → EXECUTEE ou ECHOUEE ; EXPIREE si le Porteur ne répond pas à temps. */
public enum StatutCommande {
    EN_ATTENTE,
    ENVOYEE,
    ACCUSEE,
    EXECUTEE,
    ECHOUEE,
    EXPIREE;

    public boolean estTerminal() {
        return this == EXECUTEE || this == ECHOUEE || this == EXPIREE;
    }
}
