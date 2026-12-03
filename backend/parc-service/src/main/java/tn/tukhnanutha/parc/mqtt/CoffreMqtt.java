package tn.tukhnanutha.parc.mqtt;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * AES-GCM : clé injectée, nonce aléatoire, code du Porteur authentifié pour empêcher l'échange des secrets.
 * Format {@code v<version>.<nonce>.<chiffré>} ; l'ancien format {@code <nonce>.<chiffré>} (sans version) est lu avec
 * la clé de version « 1 ». Rotation : nouvelle clé dans {@code mqtt.provisionnement.cle} avec une nouvelle
 * {@code cle-version}, anciennes clés dans {@code cles-anterieures} ({@code 1:base64,2:base64}), puis
 * {@link ProvisionnementMqtt#rechiffrerTout()} (fait aussi à chaque démarrage).
 */
@Component
public class CoffreMqtt {
    public static final String VERSION_HERITEE = "1";
    private final String versionCourante;
    private final Map<String, byte[]> cles = new HashMap<>();
    private final SecureRandom aleatoire = new SecureRandom();

    public CoffreMqtt(String cle) { this(cle, VERSION_HERITEE, ""); }

    @Autowired
    public CoffreMqtt(@Value("${mqtt.provisionnement.cle:}") String cle,
            @Value("${mqtt.provisionnement.cle-version:1}") String version,
            @Value("${mqtt.provisionnement.cles-anterieures:}") String anterieures) {
        if (cle == null || cle.isBlank()) {
            throw new IllegalStateException("Clé de chiffrement MQTT absente : définir MQTT_CLE_CHIFFREMENT "
                    + "(32 octets aléatoires en Base64). Générer .env avec infra/mosquitto/generer-secrets.ps1, "
                    + "puis le charger avant mvn spring-boot:run (voir docs/mqtt.md).");
        }
        if (version == null || !version.matches("[A-Za-z0-9_-]{1,16}")) {
            throw new IllegalArgumentException("MQTT_CLE_VERSION : 1 à 16 caractères alphanumériques");
        }
        this.versionCourante = version;
        cles.put(version, decoder(cle));
        for (String element : anterieures == null ? new String[0] : anterieures.split(",")) {
            if (element.isBlank()) continue;
            String[] morceaux = element.trim().split(":", 2);
            if (morceaux.length != 2) throw new IllegalArgumentException("MQTT_CLES_ANTERIEURES : « version:clé » attendu");
            cles.putIfAbsent(morceaux[0].trim(), decoder(morceaux[1].trim()));
        }
    }

    private static byte[] decoder(String cle) {
        byte[] octets = Base64.getDecoder().decode(cle);
        if (octets.length != 32) throw new IllegalArgumentException("Clé MQTT : 32 octets encodés en Base64 requis");
        return octets;
    }

    public String versionCourante() { return versionCourante; }

    public String generer() {
        byte[] octets = new byte[32];
        aleatoire.nextBytes(octets);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
    }

    public String chiffrer(String code, String secret) {
        byte[] nonce = new byte[12];
        aleatoire.nextBytes(nonce);
        return "v" + versionCourante + "." + Base64.getEncoder().encodeToString(nonce) + "."
                + transformer(cles.get(versionCourante), code, secret, nonce, true);
    }

    public String dechiffrer(String code, String chiffre) {
        Lecture l = Lecture.de(chiffre);
        byte[] cle = cles.get(l.version());
        if (cle == null) throw new IllegalStateException("Clé MQTT de version « " + l.version() + " » absente");
        return transformer(cle, code, l.charge(), Base64.getDecoder().decode(l.nonce()), false);
    }

    /** Version de clé utilisée par un secret chiffré. */
    public String versionDe(String chiffre) { return Lecture.de(chiffre).version(); }

    public boolean estAJour(String chiffre) { return versionCourante.equals(versionDe(chiffre)); }

    private record Lecture(String version, String nonce, String charge) {
        static Lecture de(String chiffre) {
            String[] parties = chiffre.split("\\.", 3);
            if (parties.length == 3 && parties[0].startsWith("v")) {
                return new Lecture(parties[0].substring(1), parties[1], parties[2]);
            }
            String[] anciennes = chiffre.split("\\.", 2);
            if (anciennes.length != 2) throw new IllegalStateException("Secret MQTT chiffré illisible");
            return new Lecture(VERSION_HERITEE, anciennes[0], anciennes[1]);
        }
    }

    private String transformer(byte[] cle, String code, String valeur, byte[] nonce, boolean chiffrer) {
        try {
            Cipher moteur = Cipher.getInstance("AES/GCM/NoPadding");
            moteur.init(chiffrer ? Cipher.ENCRYPT_MODE : Cipher.DECRYPT_MODE,
                    new SecretKeySpec(cle, "AES"), new GCMParameterSpec(128, nonce));
            moteur.updateAAD(code.getBytes(StandardCharsets.UTF_8));
            byte[] resultat = moteur.doFinal(chiffrer ? valeur.getBytes(StandardCharsets.UTF_8)
                    : Base64.getDecoder().decode(valeur));
            return chiffrer ? Base64.getEncoder().encodeToString(resultat) : new String(resultat, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Traitement du secret MQTT impossible");
        }
    }
}
