package tn.tukhnanutha.telemetrie.diffusion;

/** Diffuse les mesures et les changements de statut aux autres services (Alertes). */
public interface PublicateurSupervision {

    /** Ne lève jamais d'exception : un échec est journalisé. */
    void publierMesure(MesureDiffusee mesure);

    /** Ne lève jamais d'exception : un échec est journalisé. */
    void publierStatut(ChangementStatut changement);
}
