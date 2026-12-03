package tn.tukhnanutha.parc.evenement;

/** Diffuse les événements du parc aux autres services. */
public interface PublicateurEvenements {

    /** Ne lève jamais d'exception : un échec de diffusion est journalisé, pas propagé à l'utilisateur. */
    void publier(EvenementParc evenement);
}
