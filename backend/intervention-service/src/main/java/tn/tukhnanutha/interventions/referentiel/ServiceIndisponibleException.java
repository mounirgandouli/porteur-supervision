package tn.tukhnanutha.interventions.referentiel;

/** Un service interrogé ne répond pas : impossible de vérifier la demande (HTTP 503). */
public class ServiceIndisponibleException extends RuntimeException {

    public ServiceIndisponibleException(String message, Throwable cause) {
        super(message, cause);
    }
}
