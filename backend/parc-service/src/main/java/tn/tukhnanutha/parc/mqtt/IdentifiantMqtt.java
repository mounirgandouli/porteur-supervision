package tn.tukhnanutha.parc.mqtt;

import jakarta.persistence.*;

/** Secret chiffré distinct du registre public et des événements Kafka. */
@Entity
@Table(name = "identifiant_mqtt")
public class IdentifiantMqtt {
    @Id private String code;
    @Column(length = 1024) private String secretChiffre;
    /** Vrai quand le compte du broker a été créé/aligné avec ce secret (null = jamais, colonne ajoutée après coup). */
    private Boolean alignee;
    protected IdentifiantMqtt() {}
    public IdentifiantMqtt(String code, String secretChiffre) {
        this.code = code;
        this.secretChiffre = secretChiffre;
    }
    public String getCode() { return code; }
    public String getSecretChiffre() { return secretChiffre; }
    public void revoquer() { secretChiffre = null; alignee = false; }
    public boolean estAlignee() { return Boolean.TRUE.equals(alignee); }
    public void remplacerSecretChiffre(String secretChiffre) { this.secretChiffre = secretChiffre; }
}

