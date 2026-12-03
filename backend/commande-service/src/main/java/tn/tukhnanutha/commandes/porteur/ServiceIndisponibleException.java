package tn.tukhnanutha.commandes.porteur;

/** Le service Télémétrie ne répond pas : impossible de vérifier l'état du Porteur (HTTP 503). */
public class ServiceIndisponibleException extends RuntimeException {

    public ServiceIndisponibleException(String message, Throwable cause) {
        super(message, cause);
    }
}
