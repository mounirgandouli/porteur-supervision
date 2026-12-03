package tn.tukhnanutha.campagnes.domaine;

import java.util.List;

/** La validation (ou la reprise, ou la prolongation) est refusée : des écrans sont déjà pris au même créneau. */
public class ConflitsDetectesException extends OperationRefuseeException {

    private final transient List<Conflit> conflits;

    public ConflitsDetectesException(List<Conflit> conflits) {
        super("Conflit de diffusion avec " + conflits.size() + " campagne(s) sur le même écran au même créneau");
        this.conflits = List.copyOf(conflits);
    }

    public List<Conflit> conflits() {
        return conflits;
    }
}
