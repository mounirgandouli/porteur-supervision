package tn.tukhnanutha.telemetrie.demo;

public record ResultatPannesGroupe(int porteursCibles, int commandesEnvoyees, int porteursIgnoresSansEcran,
                                   PorteePannes portee, String filtre) {
}
