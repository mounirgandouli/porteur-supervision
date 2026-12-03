package tn.tukhnanutha.campagnes.domaine;

/** Un Porteur du registre (sous-ensemble de la fiche du topic « parc »). */
public record EcranParc(String code, String ville, TypePorteur type, String statutParc) {

    public boolean retire() {
        return "RETIRE".equals(statutParc);
    }
}
