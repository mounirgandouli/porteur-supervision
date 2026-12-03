package tn.tukhnanutha.telemetrie.demo;

/** Réglages utiles à l'écran de démonstration (durées affichées, plafond des demandes groupées). */
public record ConfigurationDemoDto(int periodeEnvoiSecondes, int dureeParDefautEnvois, int dureeMaxEnvois,
                                   int maxCommandesGroupe) {
}
