package tn.tukhnanutha.parc.mqtt;

public class BrokerIndisponibleException extends RuntimeException {
    public BrokerIndisponibleException() { super("Provisionnement MQTT indisponible ; réessayez ultérieurement"); }
}

